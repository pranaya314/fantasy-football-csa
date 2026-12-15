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
 * defense scoring. Half PPR and standard points are worked out by taking receptions back out.
 */
public final class EspnFeed {
    // ESPN_API_URL can point at a local mock for testing.
    private static final String API = System.getenv().getOrDefault(
            "ESPN_API_URL", "https://lm-api-reads.fantasy.espn.com/apis/v3/games/ffl/seasons");
    /**
     * One request per position: ESPN's lineup slot ID and how many players to ask for, most-rostered
     * first. That's about 1,250 players, which covers everyone who plays; anyone ESPN doesn't list
     * still shows up with zero ESPN stats.
     */
    private static final int[][] REQUESTS = {{0, 150}, {2, 300}, {4, 450}, {6, 250}, {17, 60}, {16, 40}};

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
        /** ESPN's own season position rank (its PPR "PRK"), e.g. 8 for WR8. */
        public final Map<String, Integer> espnRanks = new HashMap<>();
        /** ESPN experts' consensus average rank for this week: {PPR, STANDARD}, 0 if missing. */
        public final Map<String, double[]> expertRanks = new HashMap<>();
        private int espnPlayers;
        private int unmatched;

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

    private EspnFeed() {
    }

    /**
     * Downloads ESPN's most-rostered players plus every kicker and defense, keeps this season's
     * actual results for each completed week, and matches each player to a Sleeper ID.
     */
    public static Result load(String season, int lastCompletedWeek, PlayerMatcher matcher) throws Exception {
        Result result = new Result();
        java.util.Set<String> seen = new java.util.HashSet<>();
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
            JsonParser.forEachArrayItem(text, "players", element ->
                    addPlayer(element, season, lastCompletedWeek, matcher, seen, result));
        }
        if (loaded == 0) {
            throw lastError != null ? lastError : new IllegalStateException("ESPN returned no data.");
        }
        return result;
    }

    /** Converts one ESPN player into Sleeper-style season, recent, and weekly stats. */
    static void addPlayer(Object element, String season, int lastCompletedWeek, PlayerMatcher matcher,
            java.util.Set<String> seen, Result result) {
        Map<String, Object> entry = PlayerDatabase.object(element);
        Map<String, Object> info = PlayerDatabase.object(entry.get("player"));
        String position = POSITIONS.get((int) PlayerDatabase.number(info.get("defaultPositionId"), 0.0));
        if (position == null) {
            return;
        }
        String espnId = String.valueOf((long) PlayerDatabase.number(info.get("id"), 0.0));
        if (!seen.add(espnId)) {
            return;  // already loaded by an earlier request
        }
        result.espnPlayers++;
        String team = TEAMS.getOrDefault((int) PlayerDatabase.number(info.get("proTeamId"), 0.0), "FA");
        String sleeperId = matcher.match(espnId, PlayerDatabase.text(info.get("fullName"), ""), position, team);
        if (sleeperId == null) {
            result.unmatched++;
            return;
        }

        int firstRecentWeek = Math.max(1, lastCompletedWeek - 2);
        WeeklyLog log = new WeeklyLog(lastCompletedWeek);
        Map<String, Object> totals = new LinkedHashMap<>();
        Map<String, Object> recent = new LinkedHashMap<>();
        Object rows = info.get("stats");
        if (rows instanceof List<?> list) {
            for (Object rowValue : list) {
                Map<String, Object> row = PlayerDatabase.object(rowValue);
                int week = (int) PlayerDatabase.number(row.get("scoringPeriodId"), 0.0);
                boolean thisSeason = String.valueOf((long) PlayerDatabase.number(row.get("seasonId"), 0.0)).equals(season);
                boolean actualWeek = PlayerDatabase.number(row.get("statSourceId"), -1.0) == 0.0
                        && PlayerDatabase.number(row.get("statSplitTypeId"), -1.0) == 1.0;
                if (!thisSeason || !actualWeek || week < 1 || week > lastCompletedWeek) {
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
                add(totals, "gms_active", 1.0);
                add(totals, "pts_std", standard);
                add(totals, "pts_half_ppr", halfPpr);
                add(totals, "pts_ppr", fullPpr);
                for (String[] key : STAT_KEYS) {
                    add(totals, key[1], PlayerDatabase.number(stats.get(key[0]), 0.0));
                }
                if (week >= firstRecentWeek) {
                    add(recent, "pts_std", standard);
                    add(recent, "pts_half_ppr", halfPpr);
                    add(recent, "pts_ppr", fullPpr);
                    add(recent, "rec", receptions);
                    add(recent, "games", 1.0);
                }
            }
        }
        // ESPN's season position rank lives in ratings["0"] (scoring period 0 = the whole season).
        Map<String, Object> seasonRating = PlayerDatabase.object(PlayerDatabase.object(entry.get("ratings")).get("0"));
        int espnRank = (int) PlayerDatabase.number(seasonRating.get("positionalRanking"), 0.0);
        if (espnRank > 0) {
            result.espnRanks.put(sleeperId, espnRank);
        }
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
        result.seasonStats.put(sleeperId, totals);
        if (!recent.isEmpty()) {
            result.recentStats.put(sleeperId, recent);
        }
        result.weeklyLogs.put(sleeperId, log);
    }

    private static void add(Map<String, Object> totals, String key, double value) {
        totals.put(key, PlayerDatabase.number(totals.get(key), 0.0) + value);
    }
}
