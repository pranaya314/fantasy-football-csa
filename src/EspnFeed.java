import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads player stats from ESPN's fantasy API and converts them into the same shape the app uses
 * for Sleeper stats, keyed by Sleeper player ID, so the rest of the app works unchanged.
 *
 * ESPN's API isn't officially documented. This reads the public player list for ESPN's default
 * PPR league settings (leaguedefaults/3), whose fantasy points include ESPN's own kicker and
 * defense scoring. Half PPR and standard points are worked out by taking receptions back out,
 * which gives exactly ESPN's "Points Half PPR" and "Points Non-PPR" totals.
 *
 * Position ranks copy ESPN's Scoring Leaders page: everyone listed at a position, sorted by
 * season fantasy points, with ties going to the player on more ESPN rosters.
 */
public final class EspnFeed {
    // ESPN_API_URL can point at a local mock for testing.
    private static final String API = System.getenv().getOrDefault(
            "ESPN_API_URL", "https://lm-api-reads.fantasy.espn.com/apis/v3/games/ffl/seasons");
    /**
     * One request per position: ESPN's lineup slot ID and the most players to ask for, most-rostered
     * first. ESPN lists about 1,070 players in all (131 QBs, 249 RBs, 391 WRs, 208 TEs, 58 kickers,
     * 32 defenses), so these limits get every one of them; anyone ESPN doesn't list still shows up
     * with zero ESPN stats.
     */
    private static final int[][] REQUESTS = {{0, 200}, {2, 350}, {4, 500}, {6, 300}, {17, 80}, {16, 40}};
    /** The position each lineup slot ranks, e.g. slot 4 is ESPN's WR leaderboard. */
    private static final Map<Integer, String> SLOT_POSITIONS = Map.of(0, "QB", 2, "RB", 4, "WR", 6, "TE", 17, "K", 16, "DEF");
    private static final int REGULAR_SEASON_WEEKS = 18;

    /** ESPN's numeric team IDs. ESPN calls Washington "WSH"; the app (like Sleeper) uses "WAS". */
    private static final Map<Integer, String> TEAMS = new HashMap<>();
    /** ESPN's defaultPositionId for each position. */
    private static final Map<Integer, String> POSITIONS = Map.of(1, "QB", 2, "RB", 3, "WR", 4, "TE", 5, "K", 16, "DEF");

    static {
        String[] abbreviations = {"", "ATL", "BUF", "CHI", "CIN", "CLE", "DAL", "DEN", "DET", "GB", "TEN", "IND",
            "KC", "LV", "LAR", "MIA", "MIN", "NE", "NO", "NYG", "NYJ", "PHI", "ARI", "PIT", "LAC", "SF", "SEA",
            "TB", "WAS", "CAR", "JAX"};
        for (int id = 1; id < abbreviations.length; id++) {
            TEAMS.put(id, abbreviations[id]);
        }
        TEAMS.put(33, "BAL");
        TEAMS.put(34, "HOU");
    }

    /**
     * ESPN stat IDs and the Sleeper-style names the app already reads. For example ESPN's stat
     * "58" (receiving targets) becomes "rec_tgt".
     */
    private static final String[][] STAT_KEYS = {
        {"0", "pass_att"}, {"4", "pass_td"}, {"20", "pass_int"}, {"23", "rush_att"}, {"25", "rush_td"},
        {"53", "rec"}, {"58", "rec_tgt"}, {"43", "rec_td"}, {"72", "fum_lost"},
        {"84", "fga"}, {"87", "xpa"}, {"99", "sack"}, {"95", "int"}, {"96", "fum_rec"}, {"94", "def_td"}
    };

    /** ESPN stats converted for the app, keyed by Sleeper ID. */
    public static final class Result {
        public final Map<String, Map<String, Object>> seasonStats = new HashMap<>();
        public final Map<String, Map<String, Object>> recentStats = new HashMap<>();
        public final Map<String, WeeklyLog> weeklyLogs = new HashMap<>();
        /**
         * ESPN's season position rank in each scoring format, keyed by Sleeper ID: where the player
         * sits on ESPN's Scoring Leaders page for his position (8 means WR8).
         */
        public final Map<ScoringFormat, Map<String, Integer>> positionRanks = new EnumMap<>(ScoringFormat.class);
        /** ESPN experts' consensus average rank for this week: {PPR, STANDARD}, 0 if missing. */
        public final Map<String, double[]> expertRanks = new HashMap<>();
        /** Sleeper ID for each matched ESPN ID. */
        final Map<String, String> sleeperIds = new HashMap<>();
        /** Sleeper IDs already matched, so two ESPN players never share one. */
        private final java.util.Set<String> claimed = new java.util.HashSet<>();
        private int espnPlayers;
        private int unmatched;
        private int weeks;

        public Result() {
            for (ScoringFormat format : ScoringFormat.values()) {
                positionRanks.put(format, new HashMap<>());
            }
        }

        /** Each matched player's ESPN ID, keyed by Sleeper ID. */
        public Map<String, String> getEspnIdsBySleeperId() {
            Map<String, String> bySleeper = new HashMap<>();
            for (Map.Entry<String, String> entry : sleeperIds.entrySet()) {
                bySleeper.put(entry.getValue(), entry.getKey());
            }
            return bySleeper;
        }

        /** How many weeks the weekly logs cover: finished weeks plus this week's games already played. */
        public int getWeeks() {
            return weeks;
        }

        public int getEspnPlayers() {
            return espnPlayers;
        }

        public int getMatched() {
            return seasonStats.size();
        }

        public int getUnmatched() {
            return unmatched;
        }
    }

    /**
     * One player's line on an ESPN leaderboard: his season fantasy points in each scoring format
     * ({standard, half PPR, full PPR}) and the share of ESPN leagues that roster him.
     */
    static final class LeaderEntry {
        final String espnId;
        final String position;
        final double[] seasonPoints;
        final double percentOwned;

        LeaderEntry(String espnId, String position, double[] seasonPoints, double percentOwned) {
            this.espnId = espnId;
            this.position = position;
            this.seasonPoints = seasonPoints;
            this.percentOwned = percentOwned;
        }
    }

    private EspnFeed() {
    }

    /**
     * Downloads ESPN's most-rostered players plus every kicker and defense, keeps this season's
     * actual results for each completed week, and matches each player to a Sleeper ID.
     */
    public static Result load(String season, int lastCompletedWeek, PlayerMatcher matcher) throws Exception {
        Result result = new Result();
        java.util.Set<String> seen = new java.util.HashSet<>();
        Map<Integer, List<LeaderEntry>> leaderboards = new LinkedHashMap<>();
        int loaded = 0;
        Exception lastError = null;
        for (int[] request : REQUESTS) {
            String filter = "{\"players\":{\"filterSlotIds\":{\"value\":[" + request[0] + "]},"
                    + "\"sortPercOwned\":{\"sortPriority\":1,\"sortAsc\":false},\"limit\":" + request[1] + "}}";
            String text;
            try {
                text = PlayerDatabase.fetchJsonText(API + "/" + season
                        + "/segments/0/leaguedefaults/3?view=kona_player_info",
                        Map.of("X-Fantasy-Filter", filter));
            } catch (Exception exception) {
                lastError = exception;
                System.err.println("ESPN request failed (slot " + request[0] + "): " + exception.getMessage());
                continue;
            }
            loaded++;
            List<LeaderEntry> leaderboard = new ArrayList<>();
            JsonParser.forEachArrayItem(text, "players", element -> {
                LeaderEntry entry = addPlayer(element, season, lastCompletedWeek, matcher, seen, result);
                if (entry != null) {
                    leaderboard.add(entry);
                }
            });
            leaderboards.put(request[0], leaderboard);
        }
        if (loaded == 0) {
            throw lastError != null ? lastError : new IllegalStateException("ESPN returned no data.");
        }
        rankLikeLeaders(leaderboards, result);
        return result;
    }

    /**
     * Gives each player his place on ESPN's Scoring Leaders page for his position, in every
     * scoring format. Like ESPN, a leaderboard holds everyone eligible at that lineup slot with
     * points this season, sorted by season points, ties going to the more-rostered player.
     */
    static void rankLikeLeaders(Map<Integer, List<LeaderEntry>> leaderboards, Result result) {
        for (Map.Entry<Integer, List<LeaderEntry>> board : leaderboards.entrySet()) {
            String position = SLOT_POSITIONS.get(board.getKey());
            for (ScoringFormat format : ScoringFormat.values()) {
                int column = pointsColumn(format);
                ArrayList<LeaderEntry> scored = new ArrayList<>();
                for (LeaderEntry entry : board.getValue()) {
                    if (cents(entry.seasonPoints[column]) != 0) {
                        scored.add(entry);
                    }
                }
                scored.sort(Comparator.comparingLong((LeaderEntry entry) -> cents(entry.seasonPoints[column])).reversed()
                        .thenComparing(Comparator.comparingDouble((LeaderEntry entry) -> entry.percentOwned).reversed()));
                for (int index = 0; index < scored.size(); index++) {
                    LeaderEntry entry = scored.get(index);
                    String sleeperId = result.sleeperIds.get(entry.espnId);
                    // Someone listed here from another position still takes up a spot, as on ESPN.
                    if (sleeperId != null && entry.position.equals(position)) {
                        result.positionRanks.get(format).put(sleeperId, index + 1);
                    }
                }
            }
        }
    }

    /** Which column of {standard, half PPR, full PPR} a format uses. */
    private static int pointsColumn(ScoringFormat format) {
        if (format == ScoringFormat.STANDARD) {
            return 0;
        }
        return format == ScoringFormat.HALF_PPR ? 1 : 2;
    }

    /** Points rounded to hundredths, as ESPN shows them, so equal totals tie exactly. */
    private static long cents(double points) {
        return Math.round(points * 100.0);
    }

    /**
     * Converts one ESPN player into Sleeper-style season, recent, and weekly stats, and returns
     * his line for the leaderboard (null if he doesn't play a fantasy position).
     */
    static LeaderEntry addPlayer(Object element, String season, int lastCompletedWeek, PlayerMatcher matcher,
            java.util.Set<String> seen, Result result) {
        Map<String, Object> entry = PlayerDatabase.object(element);
        Map<String, Object> info = PlayerDatabase.object(entry.get("player"));
        String position = POSITIONS.get((int) PlayerDatabase.number(info.get("defaultPositionId"), 0.0));
        if (position == null) {
            return null;
        }
        String espnId = String.valueOf((long) PlayerDatabase.number(info.get("id"), 0.0));
        // ESPN counts games already played this week, so the app does too.
        int currentWeek = Math.max(1, Math.min(REGULAR_SEASON_WEEKS, lastCompletedWeek + 1));
        result.weeks = currentWeek;
        int firstRecentWeek = Math.max(1, lastCompletedWeek - 2);

        WeeklyLog log = new WeeklyLog(currentWeek);
        Map<String, Object> weeklyTotals = new LinkedHashMap<>();
        Map<String, Object> recent = new LinkedHashMap<>();
        Map<String, Object> seasonRow = null;
        Object rows = info.get("stats");
        if (rows instanceof List<?> list) {
            for (Object rowValue : list) {
                Map<String, Object> row = PlayerDatabase.object(rowValue);
                int week = (int) PlayerDatabase.number(row.get("scoringPeriodId"), 0.0);
                boolean thisSeason = String.valueOf((long) PlayerDatabase.number(row.get("seasonId"), 0.0)).equals(season);
                boolean actual = PlayerDatabase.number(row.get("statSourceId"), -1.0) == 0.0;
                double split = PlayerDatabase.number(row.get("statSplitTypeId"), -1.0);
                if (!thisSeason || !actual) {
                    continue;
                }
                if (split == 0.0 && week == 0) {
                    seasonRow = row;  // ESPN's own season totals
                    continue;
                }
                if (split != 1.0 || week < 1 || week > currentWeek) {
                    continue;
                }
                Map<String, Object> stats = PlayerDatabase.object(row.get("stats"));
                if (stats.isEmpty()) {
                    continue;  // ESPN lists a week with no stats when the player didn't play
                }
                double fullPpr = PlayerDatabase.number(row.get("appliedTotal"), 0.0);
                double receptions = PlayerDatabase.number(stats.get("53"), 0.0);
                double standard = fullPpr - receptions;
                double halfPpr = fullPpr - receptions * 0.5;
                log.record(week, standard, halfPpr, fullPpr);
                add(weeklyTotals, "gms_active", 1.0);
                add(weeklyTotals, "pts_std", standard);
                add(weeklyTotals, "pts_half_ppr", halfPpr);
                add(weeklyTotals, "pts_ppr", fullPpr);
                for (String[] key : STAT_KEYS) {
                    add(weeklyTotals, key[1], PlayerDatabase.number(stats.get(key[0]), 0.0));
                }
                if (week >= firstRecentWeek && week <= lastCompletedWeek) {
                    add(recent, "pts_std", standard);
                    add(recent, "pts_half_ppr", halfPpr);
                    add(recent, "pts_ppr", fullPpr);
                    add(recent, "rec", receptions);
                    add(recent, "games", 1.0);
                }
            }
        }

        // Season totals: ESPN's own season row when there is one, otherwise the weeks added up.
        Map<String, Object> totals = weeklyTotals;
        if (seasonRow != null) {
            Map<String, Object> stats = PlayerDatabase.object(seasonRow.get("stats"));
            double fullPpr = PlayerDatabase.number(seasonRow.get("appliedTotal"), 0.0);
            double receptions = PlayerDatabase.number(stats.get("53"), 0.0);
            totals = new LinkedHashMap<>();
            totals.put("gms_active", PlayerDatabase.number(weeklyTotals.get("gms_active"), 0.0));
            totals.put("pts_std", fullPpr - receptions);
            totals.put("pts_half_ppr", fullPpr - receptions * 0.5);
            totals.put("pts_ppr", fullPpr);
            for (String[] key : STAT_KEYS) {
                totals.put(key[1], PlayerDatabase.number(stats.get(key[0]), 0.0));
            }
        }
        double[] seasonPoints = {
            PlayerDatabase.number(totals.get("pts_std"), 0.0),
            PlayerDatabase.number(totals.get("pts_half_ppr"), 0.0),
            PlayerDatabase.number(totals.get("pts_ppr"), 0.0)
        };
        double percentOwned = PlayerDatabase.number(
                PlayerDatabase.object(info.get("ownership")).get("percentOwned"), 0.0);
        LeaderEntry leaderEntry = new LeaderEntry(espnId, position, seasonPoints, percentOwned);

        if (!seen.add(espnId)) {
            return leaderEntry;  // already loaded by an earlier request
        }
        result.espnPlayers++;
        String team = TEAMS.getOrDefault((int) PlayerDatabase.number(info.get("proTeamId"), 0.0), "FA");
        String sleeperId = matcher.match(espnId, PlayerDatabase.text(info.get("fullName"), ""), position, team);
        if (sleeperId == null || result.claimed.contains(sleeperId)) {
            result.unmatched++;
            return leaderEntry;  // still counts on the leaderboard, as on ESPN
        }
        result.claimed.add(sleeperId);
        result.sleeperIds.put(espnId, sleeperId);

        // ESPN's expert rankings for the coming week, keyed by week number; the consensus entry has averageRank.
        Object weekRankings = PlayerDatabase.object(info.get("rankings")).get(String.valueOf(lastCompletedWeek + 1));
        if (weekRankings instanceof List<?> rankList) {
            double[] consensus = new double[2];
            for (Object rankValue : rankList) {
                Map<String, Object> ranking = PlayerDatabase.object(rankValue);
                double average = PlayerDatabase.number(ranking.get("averageRank"), 0.0);
                String type = PlayerDatabase.text(ranking.get("rankType"), "");
                if (average > 0.0 && type.equals("PPR")) {
                    consensus[0] = average;
                } else if (average > 0.0 && type.equals("STANDARD")) {
                    consensus[1] = average;
                }
            }
            if (consensus[0] > 0.0 || consensus[1] > 0.0) {
                result.expertRanks.put(sleeperId, consensus);
            }
        }
        if (!totals.isEmpty()) {
            result.seasonStats.put(sleeperId, totals);
        }
        if (!recent.isEmpty()) {
            result.recentStats.put(sleeperId, recent);
        }
        result.weeklyLogs.put(sleeperId, log);
        return leaderEntry;
    }

    private static void add(Map<String, Object> totals, String key, double value) {
        totals.put(key, PlayerDatabase.number(totals.get(key), 0.0) + value);
    }
}
