import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PlayerDatabase {
    // SLEEPER_API_URL can point the app at a local mock server for testing.
    private static final String SLEEPER_API =
            System.getenv().getOrDefault("SLEEPER_API_URL", "https://api.sleeper.app/v1");
    // The NFL schedule lives on a different Sleeper host; SLEEPER_SCHEDULE_URL can point at a mock.
    private static final String SCHEDULE_API = System.getenv().getOrDefault(
            "SLEEPER_SCHEDULE_URL", "https://api.sleeper.com/schedule/nfl/regular");
    public static final int TRENDING_LOOKBACK_HOURS = 24;
    private static final int TRENDING_LIMIT = 50;
    private static final int REGULAR_SEASON_WEEKS = 18;
    private static final int RECENT_WEEKS = 3;
    private static final List<String> POSITIONS = List.of("QB", "RB", "WR", "TE", "K", "DEF");
    private volatile ArrayList<Player> players = new ArrayList<>();
    private volatile ArrayList<WaiverTarget> waiverTargets = new ArrayList<>();
    private volatile boolean trendingAvailable = false;
    private volatile String season = resolveSeason();
    private volatile int currentWeek = 1;
    private volatile String source = "Loading";
    private volatile String dataNote = "Loading live NFL data.";
    private volatile boolean loading = true;
    /** positionRanks.get(format).get(playerId) = 1 for the best player at that position. */
    private volatile Map<ScoringFormat, Map<String, Integer>> positionRanks = new EnumMap<>(ScoringFormat.class);
    private volatile Matchups matchups = Matchups.empty(1);

    public PlayerDatabase() {
        players = createSamplePlayers();
        positionRanks = rankByPosition(players);
        source = "Sample fallback";
        dataNote = "Loading live NFL data. Showing sample players while the feed loads.";
    }

    public synchronized void refresh() {
        ArrayList<Player> loadedPlayers = new ArrayList<>();
        ArrayList<WaiverTarget> loadedTargets = new ArrayList<>();
        boolean loadedTrending = false;
        Matchups loadedMatchups = null;
        String loadedSeason = resolveSeason();
        int week = 1;
        String loadedSource = "Sleeper";
        String note = "Live player and season stats from Sleeper.";
        try {
            Map<String, Object> state = object(fetchJson(SLEEPER_API + "/state/nfl"));
            if (state.get("season") != null) {
                loadedSeason = String.valueOf(state.get("season"));
            }
            week = Math.max(1, (int) number(state.get("week"), 1.0));

            Map<String, Object> seasonStats = object(fetchJson(
                    SLEEPER_API + "/stats/nfl/regular/" + loadedSeason));
            int lastCompletedWeek = Math.min(REGULAR_SEASON_WEEKS, week - 1);
            Map<String, WeeklyLog> weeklyLogs = new HashMap<>();
            Map<String, double[]> allowedTotals = new HashMap<>();
            Map<String, Integer> allowedGames = new HashMap<>();
            Map<String, Map<String, Object>> recentStats = loadWeeklyStats(
                    loadedSeason, lastCompletedWeek, weeklyLogs, allowedTotals, allowedGames);
            loadedMatchups = loadMatchups(loadedSeason, week, allowedTotals, allowedGames);
            String playerPayload = fetchJsonText(SLEEPER_API + "/players/nfl");
            loadedPlayers.addAll(buildPlayers(playerPayload, seasonStats, recentStats));
            for (Player player : loadedPlayers) {
                player.setWeeklyLog(weeklyLogs.getOrDefault(
                        player.getId(), new WeeklyLog(lastCompletedWeek)));
            }
            // Trending adds are a bonus: if they fail, keep the player board anyway.
            try {
                loadedTargets = buildWaiverTargets(fetchJson(SLEEPER_API
                        + "/players/nfl/trending/add?lookback_hours=" + TRENDING_LOOKBACK_HOURS
                        + "&limit=" + TRENDING_LIMIT), loadedPlayers);
                loadedTrending = true;
            } catch (Exception trendingException) {
                System.err.println("Trending adds unavailable: " + trendingException.getMessage());
            }
        } catch (Exception exception) {
            if (!players.isEmpty() && source.equals("Sleeper")) {
                dataNote = "Live refresh failed; showing the last successful player feed.";
                System.err.println("Live NFL data refresh failed: " + exception.getMessage());
                loading = false;
                return;
            }
            loadedPlayers.addAll(createSamplePlayers());
            loadedSource = "Sample fallback";
            note = "Sleeper data could not be reached. Showing sample players instead.";
            System.err.println("Live NFL data unavailable: " + exception.getMessage());
        }

        Collections.sort(loadedPlayers);
        positionRanks = rankByPosition(loadedPlayers);
        matchups = loadedMatchups != null ? loadedMatchups : Matchups.empty(week);
        players = loadedPlayers;
        waiverTargets = loadedTargets;
        trendingAvailable = loadedTrending;
        season = loadedSeason;
        currentWeek = week;
        source = loadedSource;
        dataNote = note;
        loading = false;
    }

    public List<Player> getPlayers(String position, String search, ScoringFormat format, int limit) {
        ArrayList<Player> matches = new ArrayList<>();
        String normalizedPosition = position == null ? "ALL" : position.toUpperCase(Locale.ROOT);
        String query = search == null ? "" : search.trim();
        Map<String, Integer> matchScores = new HashMap<>();
        for (Player player : players) {
            boolean positionMatch = normalizedPosition.equals("ALL")
                    || normalizedPosition.equals(player.getPosition());
            if (!positionMatch) {
                continue;
            }
            int score = query.isEmpty() ? 1 : NameSearch.score(player.getName(), player.getTeam(), query);
            if (score > 0) {
                matches.add(player);
                matchScores.put(player.getId(), score);
            }
        }
        // Closer name matches first (exact before typo), then higher ratings.
        matches.sort(Comparator.comparingInt((Player player) -> matchScores.get(player.getId()))
                .thenComparingDouble(player -> player.getRating(format)).reversed());
        if (limit > 0 && matches.size() > limit) {
            return new ArrayList<>(matches.subList(0, limit));
        }
        return matches;
    }

    public Player findPlayer(String id) {
        return findPlayer(players, id);
    }

    /** Linear search through a list of players by Sleeper ID. */
    static Player findPlayer(List<Player> playerList, String id) {
        for (Player player : playerList) {
            if (player.getId().equals(id)) {
                return player;
            }
        }
        return null;
    }

    public Matchups getMatchups() {
        return matchups;
    }

    /**
     * Downloads the season schedule and builds this week's matchups. If the schedule can't be
     * loaded, matchups still work from the defense numbers, just without opponents or byes.
     */
    private static Matchups loadMatchups(String season, int week,
            Map<String, double[]> allowedTotals, Map<String, Integer> allowedGames) {
        Map<String, Matchups.Game> games = new HashMap<>();
        Set<String> scheduledTeams = new HashSet<>();
        try {
            Object schedule = fetchJson(SCHEDULE_API + "/" + season);
            if (schedule instanceof List<?> entries) {
                for (Object entry : entries) {
                    Map<String, Object> game = object(entry);
                    String home = text(game.get("home"), "");
                    String away = text(game.get("away"), "");
                    if (home.isEmpty() || away.isEmpty()) {
                        continue;
                    }
                    scheduledTeams.add(home);
                    scheduledTeams.add(away);
                    if ((int) number(game.get("week"), 0.0) == week) {
                        String date = text(game.get("date"), "");
                        String status = text(game.get("status"), "");
                        games.put(home, new Matchups.Game(away, true, date, status));
                        games.put(away, new Matchups.Game(home, false, date, status));
                    }
                }
            }
        } catch (Exception exception) {
            System.err.println("NFL schedule unavailable: " + exception.getMessage());
        }
        return new Matchups(week, games, scheduledTeams, allowedTotals, allowedGames);
    }

    /** 1 = best at the player's position in this scoring format; 0 = unranked (no games yet). */
    public int getPositionRank(Player player, ScoringFormat format) {
        Map<String, Integer> ranks = positionRanks.get(format);
        return ranks == null ? 0 : ranks.getOrDefault(player.getId(), 0);
    }

    public Map<String, Integer> getPositionRanks(ScoringFormat format) {
        return positionRanks.getOrDefault(format, Collections.emptyMap());
    }

    /**
     * Ranks players within their position by rating, separately for each scoring format.
     * Players who haven't played a game aren't ranked.
     */
    static Map<ScoringFormat, Map<String, Integer>> rankByPosition(List<Player> playerList) {
        Map<ScoringFormat, Map<String, Integer>> result = new EnumMap<>(ScoringFormat.class);
        for (ScoringFormat format : ScoringFormat.values()) {
            ArrayList<Player> sorted = new ArrayList<>();
            for (Player player : playerList) {
                if (player.getGames() > 0.0) {
                    sorted.add(player);
                }
            }
            sorted.sort(Comparator.comparingDouble((Player player) -> player.getRating(format)).reversed());
            Map<String, Integer> ranks = new HashMap<>();
            Map<String, Integer> countByPosition = new HashMap<>();
            for (Player player : sorted) {
                int rank = countByPosition.merge(player.getPosition(), 1, Integer::sum);
                ranks.put(player.getId(), rank);
            }
            result.put(format, ranks);
        }
        return result;
    }

    /** Trending pickups, most added first. Empty until live data has loaded. */
    public List<WaiverTarget> getWaiverTargets() {
        return new ArrayList<>(waiverTargets);
    }

    public boolean isTrendingAvailable() {
        return trendingAvailable;
    }

    /**
     * Turns Sleeper's trending list ([{"player_id": "...", "count": 123}, ...]) into
     * WaiverTargets. Players outside this app (kickers, defenses, inactive players) are skipped.
     */
    static ArrayList<WaiverTarget> buildWaiverTargets(Object trendingJson, List<Player> playerList) {
        if (!(trendingJson instanceof List<?> entries)) {
            throw new IllegalStateException("Trending data was not a list.");
        }
        ArrayList<WaiverTarget> targets = new ArrayList<>();
        for (Object entry : entries) {
            Map<String, Object> data = object(entry);
            Player player = findPlayer(playerList, text(data.get("player_id"), ""));
            if (player != null) {
                targets.add(new WaiverTarget(player, (int) number(data.get("count"), 0.0)));
            }
        }
        Collections.sort(targets);
        return targets;
    }

    public List<Player> getPlayers() {
        return new ArrayList<>(players);
    }

    public int size() {
        return players.size();
    }

    public String getSeason() {
        return season;
    }

    public int getCurrentWeek() {
        return currentWeek;
    }

    public String getSource() {
        return source;
    }

    public String getDataNote() {
        return dataNote;
    }

    /** True until the first attempt to load live data has finished (success or failure). */
    public boolean isLoading() {
        return loading;
    }

    private static String resolveSeason() {
        int year = Year.now().getValue();
        Month month = Month.from(java.time.LocalDate.now());
        if (month.getValue() <= Month.JULY.getValue()) {
            year--;
        }
        return String.valueOf(year);
    }

    /**
     * Loads every completed week. Each player's points go into their WeeklyLog, and the last
     * three weeks are also added up for the "recent" numbers. Returns those recent totals.
     */
    private static Map<String, Map<String, Object>> loadWeeklyStats(
            String season, int lastCompletedWeek, Map<String, WeeklyLog> weeklyLogs,
            Map<String, double[]> allowedTotals, Map<String, Integer> allowedGames) {
        Map<String, Map<String, Object>> recentTotals = new LinkedHashMap<>();
        int firstRecentWeek = Math.max(1, lastCompletedWeek - RECENT_WEEKS + 1);
        for (int week = 1; week <= lastCompletedWeek; week++) {
            String weekPayload;
            try {
                weekPayload = fetchJsonText(SLEEPER_API + "/stats/nfl/regular/" + season + "/" + week);
            } catch (Exception exception) {
                System.err.println("Stats unavailable for week " + week + ": " + exception.getMessage());
                continue;
            }
            final int thisWeek = week;
            final boolean recentWeek = week >= firstRecentWeek;
            // Read one player at a time so the whole week never sits in memory as a map.
            JsonParser.forEachObjectEntry(weekPayload, (playerId, value) -> {
                Map<String, Object> weekly = object(value);
                // Team defenses (keyed "BUF") list the fantasy points they gave up to each position.
                if (weekly.containsKey("fan_pts_allow_wr")) {
                    double[] totals = allowedTotals.computeIfAbsent(
                            playerId, team -> new double[Matchups.POSITIONS.length]);
                    for (int i = 0; i < Matchups.ALLOWED_KEYS.length; i++) {
                        totals[i] += number(weekly.get(Matchups.ALLOWED_KEYS[i]), 0.0);
                    }
                    allowedGames.merge(playerId, 1, Integer::sum);
                }
                boolean played = number(weekly.get("gms_active"), 0.0) >= 1.0
                        || number(weekly.get("gp"), 0.0) >= 1.0
                        || weekly.containsKey("pts_std");
                if (!played) {
                    return;
                }
                double receptions = number(weekly.get("rec"), 0.0);
                double standard = number(weekly.get("pts_std"), 0.0);
                double halfPpr = number(weekly.get("pts_half_ppr"), standard + receptions * 0.5);
                double fullPpr = number(weekly.get("pts_ppr"), standard + receptions);
                weeklyLogs.computeIfAbsent(playerId, id -> new WeeklyLog(lastCompletedWeek))
                        .record(thisWeek, standard, halfPpr, fullPpr);
                if (recentWeek) {
                    Map<String, Object> totals = recentTotals.computeIfAbsent(
                            playerId, id -> new LinkedHashMap<>());
                    add(totals, "pts_std", standard);
                    add(totals, "pts_half_ppr", halfPpr);
                    add(totals, "pts_ppr", fullPpr);
                    add(totals, "rec", receptions);
                    add(totals, "games", number(weekly.get("gms_active"), 1.0));
                }
            });
        }
        return recentTotals;
    }

    private static ArrayList<Player> buildPlayers(
            String playerPayload,
            Map<String, Object> seasonStats,
            Map<String, Map<String, Object>> recentStats) {
        ArrayList<Player> result = new ArrayList<>();
        JsonParser.forEachObjectEntry(playerPayload, (playerId, playerValue) -> {
            Map<String, Object> data = object(playerValue);
            String position = text(data.get("position"), "");
            // Team defenses may not carry an "active" flag, so only skip ones marked inactive.
            boolean active = position.equals("DEF")
                    ? !Boolean.FALSE.equals(data.get("active"))
                    : Boolean.TRUE.equals(data.get("active"));
            if (!active || !POSITIONS.contains(position)) {
                return;
            }
            Map<String, Object> stats = object(seasonStats.get(playerId));
            Map<String, Object> recent = recentStats.getOrDefault(playerId, Collections.emptyMap());
            double games = number(stats.get("gms_active"), number(stats.get("gp"), 0.0));
            double seasonStandard = scoringPoints(stats, "pts_std", 0.0);
            double seasonHalfPpr = scoringPoints(stats, "pts_half_ppr", seasonStandard);
            double seasonPpr = scoringPoints(stats, "pts_ppr", seasonHalfPpr);
            double recentGames = number(recent.get("games"), 0.0);
            boolean recentAvailable = recentGames > 0.0;
            double recentHalfPpr = number(recent.get("pts_half_ppr"), 0.0);
            double receptions = number(stats.get("rec"), 0.0);
            double rushAttempts = number(stats.get("rush_att"), 0.0);
            double targets = number(stats.get("rec_tgt"), 0.0);
            double passAttempts = number(stats.get("pass_att"), 0.0);
            double touchdowns;
            double turnovers;
            if (position.equals("DEF")) {
                touchdowns = number(stats.get("def_td"), 0.0) + number(stats.get("def_st_td"), 0.0);
                turnovers = 0.0;
            } else {
                touchdowns = number(stats.get("pass_td"), 0.0)
                        + number(stats.get("rush_td"), 0.0)
                        + number(stats.get("rec_td"), 0.0);
                turnovers = number(stats.get("pass_int"), 0.0)
                        + number(stats.get("fum_lost"), 0.0);
            }
            double opportunity;
            if (position.equals("QB")) {
                opportunity = passAttempts + rushAttempts;
            } else if (position.equals("RB")) {
                opportunity = rushAttempts + targets;
            } else if (position.equals("K")) {
                opportunity = number(stats.get("fga"), 0.0) + number(stats.get("xpa"), 0.0);
            } else if (position.equals("DEF")) {
                opportunity = number(stats.get("sack"), 0.0) + number(stats.get("int"), 0.0)
                        + number(stats.get("fum_rec"), 0.0);
            } else {
                opportunity = targets;
            }

            String name = text(data.get("full_name"), "");
            if (name.isEmpty()) {
                name = (text(data.get("first_name"), "") + " "
                        + text(data.get("last_name"), "")).trim();
            }
            // Defenses are stored under their team abbreviation, e.g. "BUF".
            String team = text(data.get("team"), position.equals("DEF") ? playerId : "FA");
            if (name.isEmpty()) {
                name = position.equals("DEF") ? team + " Defense" : "Unknown player";
            }
            Player player = createPlayer(
                    playerId,
                    name,
                    team,
                    position,
                    text(data.get("injury_status"), ""),
                    (int) number(data.get("years_exp"), 99.0),
                    games,
                    seasonStandard,
                    seasonHalfPpr,
                    seasonPpr,
                    receptions,
                    rushAttempts,
                    targets,
                    passAttempts,
                    touchdowns,
                    turnovers,
                    recentHalfPpr,
                    recentGames,
                    number(recent.get("rec"), 0.0),
                    opportunity,
                    recentAvailable);
            result.add(player);
        });
        return result;
    }

    private static Player createPlayer(
            String id, String name, String team, String position, String injuryStatus,
            int yearsExperience,
            double games, double standard, double halfPpr, double ppr, double receptions,
            double rushAttempts, double targets, double passAttempts, double touchdowns,
            double turnovers, double recentPoints, double recentGames, double recentReceptions,
            double opportunity, boolean recentAvailable) {
        if (position.equals("QB")) {
            return new Quarterback(id, name, team, injuryStatus, yearsExperience, games, standard, halfPpr,
                    ppr, receptions, rushAttempts, targets, passAttempts, touchdowns,
                    turnovers, recentPoints, recentGames, recentReceptions, opportunity,
                    recentAvailable);
        }
        if (position.equals("RB")) {
            return new RunningBack(id, name, team, injuryStatus, yearsExperience, games, standard, halfPpr,
                    ppr, receptions, rushAttempts, targets, passAttempts, touchdowns,
                    turnovers, recentPoints, recentGames, recentReceptions, opportunity,
                    recentAvailable);
        }
        if (position.equals("WR")) {
            return new WideReceiver(id, name, team, injuryStatus, yearsExperience, games, standard, halfPpr,
                    ppr, receptions, rushAttempts, targets, passAttempts, touchdowns,
                    turnovers, recentPoints, recentGames, recentReceptions, opportunity,
                    recentAvailable);
        }
        if (position.equals("K")) {
            return new Kicker(id, name, team, injuryStatus, yearsExperience, games, standard, halfPpr,
                    ppr, receptions, rushAttempts, targets, passAttempts, touchdowns,
                    turnovers, recentPoints, recentGames, recentReceptions, opportunity,
                    recentAvailable);
        }
        if (position.equals("DEF")) {
            return new Defense(id, name, team, injuryStatus, yearsExperience, games, standard, halfPpr,
                    ppr, receptions, rushAttempts, targets, passAttempts, touchdowns,
                    turnovers, recentPoints, recentGames, recentReceptions, opportunity,
                    recentAvailable);
        }
        return new TightEnd(id, name, team, injuryStatus, yearsExperience, games, standard, halfPpr,
                ppr, receptions, rushAttempts, targets, passAttempts, touchdowns,
                turnovers, recentPoints, recentGames, recentReceptions, opportunity,
                recentAvailable);
    }

    private static double scoringPoints(Map<String, Object> stats, String key, double fallback) {
        if (stats.containsKey(key)) {
            return number(stats.get(key), fallback);
        }
        double result = number(stats.get("pass_yd"), 0.0) / 25.0
                + number(stats.get("pass_td"), 0.0) * 4.0
                - number(stats.get("pass_int"), 0.0) * 2.0
                + number(stats.get("rush_yd"), 0.0) / 10.0
                + number(stats.get("rush_td"), 0.0) * 6.0
                + number(stats.get("rec_yd"), 0.0) / 10.0
                + number(stats.get("rec_td"), 0.0) * 6.0
                - number(stats.get("fum_lost"), 0.0) * 2.0;
        if (key.equals("pts_half_ppr")) {
            result += number(stats.get("rec"), 0.0) * 0.5;
        } else if (key.equals("pts_ppr")) {
            result += number(stats.get("rec"), 0.0);
        }
        return result == 0.0 ? fallback : result;
    }

    private static Object fetchJson(String address) throws Exception {
        return JsonParser.parse(fetchJsonText(address));
    }

    private static String fetchJsonText(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(address).toURL().openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("User-Agent", "FantasyFootballRookieRater/1.0");
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            if (status < 200 || status >= 300) {
                throw new IllegalStateException("Data API returned HTTP " + status + ".");
            }
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    body.append(line);
                }
            }
            return body.toString();
        } finally {
            connection.disconnect();
        }
    }

    private static Map<String, Object> object(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                result.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return result;
        }
        return Collections.emptyMap();
    }

    private static String text(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private static void add(Map<String, Object> totals, String key, double value) {
        totals.put(key, number(totals.get(key), 0.0) + value);
    }

    private static ArrayList<Player> createSamplePlayers() {
        ArrayList<Player> sample = new ArrayList<>();
        sample.add(new Quarterback("4984", "Josh Allen", "BUF", "", 8, 12,
                271.4, 271.9, 272.4, 1, 81, 1, 354, 27, 13,
                72, 3, 1, 436, true));
        sample.add(new RunningBack("9509", "Bijan Robinson", "ATL", "", 3, 12,
                196.2, 217.7, 239.2, 43, 227, 58, 0, 8, 5,
                52, 3, 13, 285, true));
        sample.add(new WideReceiver("7547", "Amon-Ra St. Brown", "DET", "", 4, 12,
                148.8, 190.3, 231.8, 83, 2, 116, 0, 8, 2,
                43, 3, 83, 118, true));
        sample.add(new TightEnd("4217", "George Kittle", "SF", "", 8, 12,
                115, 145, 175, 45, 0, 68, 0, 7, 1,
                30, 3, 45, 68, true));
        return sample;
    }
}
