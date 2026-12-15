import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Game-day live stats. For the players someone looks up, it asks ESPN's fantasy API for this
 * week's points and stats so far, and ESPN's public NFL scoreboard for each game's score and
 * clock. Answers are kept for 30 seconds, so many people watching at once (or a page refreshing
 * every 30 seconds) still means at most one ESPN request per player every 30 seconds.
 */
public final class LiveFeed {
    /** Downloads a URL as text, with request headers. Tests swap in fake ESPN answers. */
    public interface Fetcher {
        String fetch(String url, Map<String, String> headers) throws Exception;
    }

    /** The lines for one lookup, how fresh they are, and any problem worth telling the visitor. */
    public static final class Report {
        private final List<LiveLine> lines;
        private final long updatedAt;
        private final String note;

        Report(List<LiveLine> lines, long updatedAt, String note) {
            this.lines = lines;
            this.updatedAt = updatedAt;
            this.note = note;
        }

        public List<LiveLine> getLines() {
            return lines;
        }

        /** When the oldest data in this report came from ESPN, in epoch milliseconds. */
        public long getUpdatedAt() {
            return updatedAt;
        }

        public String getNote() {
            return note;
        }
    }

    /** This week's ESPN numbers for one player, as last downloaded. */
    static final class WeekRow {
        final boolean listed;
        final Map<String, Double> stats;
        final double pprPoints;
        final double projectedPpr;
        final double projectedReceptions;
        final long fetchedAt;

        WeekRow(boolean listed, Map<String, Double> stats, double pprPoints, double projectedPpr,
                double projectedReceptions, long fetchedAt) {
            this.listed = listed;
            this.stats = stats;
            this.pprPoints = pprPoints;
            this.projectedPpr = projectedPpr;
            this.projectedReceptions = projectedReceptions;
            this.fetchedAt = fetchedAt;
        }
    }

    public static final long CACHE_MILLIS = 30_000;
    /** Old answers are still shown if ESPN stops answering, but not forever. */
    private static final long KEEP_MILLIS = 10 * 60_000;
    public static final int MAX_PLAYERS = 25;

    private final Fetcher fetcher;
    private final LongSupplier clock;
    private final String fantasyApi;
    private final String scoreboardApi;
    private final Map<String, WeekRow> rows = new HashMap<>();
    private Map<String, LiveGame> games;
    private String gamesKey = "";
    private long gamesFetchedAt;

    public LiveFeed(Fetcher fetcher, LongSupplier clock, String fantasyApi, String scoreboardApi) {
        this.fetcher = fetcher;
        this.clock = clock;
        this.fantasyApi = fantasyApi;
        this.scoreboardApi = scoreboardApi;
    }

    /** The real feed: ESPN over the internet. ESPN_API_URL and ESPN_SCOREBOARD_URL can point at mocks. */
    public static LiveFeed fromEnvironment() {
        return new LiveFeed(
                (url, headers) -> PlayerDatabase.fetchJsonText(url, headers, 5_000, 10_000),
                System::currentTimeMillis,
                System.getenv().getOrDefault("ESPN_API_URL",
                        "https://lm-api-reads.fantasy.espn.com/apis/v3/games/ffl/seasons"),
                System.getenv().getOrDefault("ESPN_SCOREBOARD_URL",
                        "https://site.api.espn.com/apis/site/v2/sports/football/nfl/scoreboard"));
    }

    /**
     * Live lines for these players this week.
     *
     * @param espnIds each player's ESPN ID, keyed by Sleeper ID (players without one get no live stats)
     */
    public synchronized Report lookUp(List<Player> players, Map<String, String> espnIds, String season, int week) {
        long now = clock.getAsLong();
        StringBuilder problems = new StringBuilder();
        rows.values().removeIf(row -> now - row.fetchedAt > KEEP_MILLIS);

        // 1. The scoreboard: every game this week. ESPN's plain scoreboard shows the current
        //    week; if that's a different week from the app's, ask for the app's week by number.
        String key = season + "/" + week;
        if (games == null || !key.equals(gamesKey) || now - gamesFetchedAt >= CACHE_MILLIS) {
            try {
                String text = fetcher.fetch(scoreboardApi, Map.of());
                if (scoreboardWeek(text) != week) {
                    String byWeek = fetcher.fetch(scoreboardApi + "?seasontype=2&week=" + week + "&dates=" + season, Map.of());
                    if (!parseScoreboard(byWeek).isEmpty()) {
                        text = byWeek;
                    }
                }
                games = parseScoreboard(text);
                gamesKey = key;
                gamesFetchedAt = now;
            } catch (Exception exception) {
                System.err.println("ESPN scoreboard unavailable: " + exception.getMessage());
                if (!key.equals(gamesKey)) {
                    games = null;
                }
                problems.append("ESPN's scoreboard didn't answer, so game scores may be missing or old. ");
            }
        }

        // 2. Player stats: one request for everyone whose numbers are more than 30 seconds old.
        List<String> stale = new ArrayList<>();
        for (Player player : players) {
            String espnId = espnIds.get(player.getId());
            WeekRow row = espnId == null ? null : rows.get(week + ":" + espnId);
            if (espnId != null && (row == null || now - row.fetchedAt >= CACHE_MILLIS) && !stale.contains(espnId)) {
                stale.add(espnId);
            }
        }
        if (!stale.isEmpty()) {
            try {
                // No "limit": ESPN refuses a limit without a sort order.
                String filter = "{\"players\":{\"filterIds\":{\"value\":[" + String.join(",", stale) + "]}}}";
                String text = fetcher.fetch(fantasyApi + "/" + season
                        + "/segments/0/leaguedefaults/3?view=kona_player_info&scoringPeriodId=" + week,
                        Map.of("X-Fantasy-Filter", filter));
                Map<String, WeekRow> fresh = new HashMap<>();
                JsonParser.forEachArrayItem(text, "players", element -> {
                    Map<String, Object> info = PlayerDatabase.object(PlayerDatabase.object(element).get("player"));
                    String espnId = String.valueOf((long) PlayerDatabase.number(info.get("id"), 0.0));
                    fresh.put(espnId, parseWeekRow(info, season, week, now));
                });
                for (String espnId : stale) {
                    rows.put(week + ":" + espnId, fresh.getOrDefault(espnId,
                            new WeekRow(false, Map.of(), 0.0, 0.0, 0.0, now)));
                }
            } catch (Exception exception) {
                System.err.println("ESPN live stats unavailable: " + exception.getMessage());
                problems.append("ESPN's live stats didn't answer, so the numbers may be a few minutes old. ");
            }
        }

        // 3. Put each player's numbers together with his game.
        List<LiveLine> lines = new ArrayList<>();
        long oldest = gamesFetchedAt > 0 ? gamesFetchedAt : now;
        for (Player player : players) {
            String espnId = espnIds.get(player.getId());
            WeekRow row = espnId == null ? null : rows.get(week + ":" + espnId);
            if (row != null) {
                oldest = Math.min(oldest, row.fetchedAt);
            }
            LiveGame game = gameFor(player.getTeam(), games);
            lines.add(row == null
                    ? new LiveLine(player, game, false, Map.of(), 0.0, 0.0, 0.0)
                    : new LiveLine(player, game, row.listed, row.stats, row.pprPoints,
                            row.projectedPpr, row.projectedReceptions));
        }
        return new Report(lines, oldest, problems.toString().trim());
    }

    /** A team's game this week; no game on the scoreboard means a bye. */
    static LiveGame gameFor(String team, Map<String, LiveGame> games) {
        if (team == null || team.isEmpty() || team.equals("FA")) {
            return LiveGame.none("FA", "Free agent");
        }
        if (games == null) {
            return LiveGame.none(team, "Game info unavailable");
        }
        if (games.isEmpty()) {
            return LiveGame.none(team, "No games this week");
        }
        LiveGame game = games.get(team);
        return game != null ? game : LiveGame.bye(team);
    }

    /** The week number a scoreboard is for, or -1 if it doesn't say. */
    static int scoreboardWeek(String json) {
        Object week = PlayerDatabase.object(PlayerDatabase.object(JsonParser.parse(json)).get("week")).get("number");
        return (int) PlayerDatabase.number(week, -1.0);
    }

    /** Reads ESPN's scoreboard into each team's game, keyed by the app's team abbreviation. */
    static Map<String, LiveGame> parseScoreboard(String json) {
        Map<String, LiveGame> result = new LinkedHashMap<>();
        Object events = PlayerDatabase.object(JsonParser.parse(json)).get("events");
        if (!(events instanceof List<?> eventList)) {
            return result;
        }
        for (Object eventValue : eventList) {
            Map<String, Object> event = PlayerDatabase.object(eventValue);
            Object competitions = event.get("competitions");
            if (!(competitions instanceof List<?> competitionList) || competitionList.isEmpty()) {
                continue;
            }
            Map<String, Object> competition = PlayerDatabase.object(competitionList.get(0));
            Map<String, Object> status = PlayerDatabase.object(competition.get("status"));
            Map<String, Object> type = PlayerDatabase.object(status.get("type"));
            GameState state = GameState.fromEspn(PlayerDatabase.text(type.get("state"), "pre"));
            String detail = PlayerDatabase.text(type.get("shortDetail"), state.getLabel());
            String kickoff = PlayerDatabase.text(event.get("date"), "");
            Object competitors = competition.get("competitors");
            if (!(competitors instanceof List<?> sides) || sides.size() != 2) {
                continue;
            }
            String[] teams = new String[2];
            int[] scores = new int[2];
            boolean[] home = new boolean[2];
            for (int side = 0; side < 2; side++) {
                Map<String, Object> competitor = PlayerDatabase.object(sides.get(side));
                teams[side] = appTeam(PlayerDatabase.text(
                        PlayerDatabase.object(competitor.get("team")).get("abbreviation"), ""));
                scores[side] = parseScore(competitor.get("score"));
                home[side] = "home".equals(competitor.get("homeAway"));
            }
            for (int side = 0; side < 2; side++) {
                int other = 1 - side;
                result.put(teams[side], new LiveGame(teams[side], teams[other], home[side],
                        scores[side], scores[other], state, detail, kickoff));
            }
        }
        return result;
    }

    /** Pulls this week's actual stats and ESPN's projection out of one ESPN player. */
    static WeekRow parseWeekRow(Map<String, Object> info, String season, int week, long now) {
        Map<String, Double> stats = new LinkedHashMap<>();
        double points = 0.0;
        double projected = 0.0;
        double projectedReceptions = 0.0;
        if (info.get("stats") instanceof List<?> statRows) {
            for (Object rowValue : statRows) {
                Map<String, Object> row = PlayerDatabase.object(rowValue);
                boolean thisWeek = String.valueOf((long) PlayerDatabase.number(row.get("seasonId"), 0.0)).equals(season)
                        && PlayerDatabase.number(row.get("scoringPeriodId"), -1.0) == week
                        && PlayerDatabase.number(row.get("statSplitTypeId"), -1.0) == 1.0;
                if (!thisWeek) {
                    continue;
                }
                double source = PlayerDatabase.number(row.get("statSourceId"), -1.0);
                Map<String, Object> values = PlayerDatabase.object(row.get("stats"));
                if (source == 0.0) {
                    points = PlayerDatabase.number(row.get("appliedTotal"), 0.0);
                    for (Map.Entry<String, Object> value : values.entrySet()) {
                        stats.put(value.getKey(), PlayerDatabase.number(value.getValue(), 0.0));
                    }
                } else if (source == 1.0) {
                    projected = PlayerDatabase.number(row.get("appliedTotal"), 0.0);
                    projectedReceptions = PlayerDatabase.number(values.get("53"), 0.0);
                }
            }
        }
        return new WeekRow(true, stats, points, projected, projectedReceptions, now);
    }

    /** ESPN calls Washington "WSH"; the app (like Sleeper) uses "WAS". */
    static String appTeam(String espnAbbreviation) {
        return espnAbbreviation.equals("WSH") ? "WAS" : espnAbbreviation;
    }

    private static int parseScore(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }
}
