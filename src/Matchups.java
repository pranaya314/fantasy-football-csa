import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * This week's NFL games, which teams are on bye, and how many fantasy points each defense
 * gives up to each position.
 *
 * The "allowed" numbers come from Sleeper's weekly team-defense stats (fan_pts_allow_qb,
 * fan_pts_allow_rb, ...), averaged over every game that defense has played. They're stored in
 * a 2D array: allowedPerGame[team][position].
 */
public class Matchups {
    /** A matchup can raise or lower a projection by at most 25%. */
    public static final double MAX_SWING = 0.25;
    public static final String[] POSITIONS = {"QB", "RB", "WR", "TE", "K", "DEF"};
    /** Sleeper's stat key for points allowed to each position, in the same order. */
    public static final String[] ALLOWED_KEYS = {
        "fan_pts_allow_qb", "fan_pts_allow_rb", "fan_pts_allow_wr",
        "fan_pts_allow_te", "fan_pts_allow_k", "fan_pts_allow_def"
    };

    /** One team's game this week. */
    public static class Game {
        private final String opponent;
        private final boolean home;
        private final String date;
        private final String status;

        public Game(String opponent, boolean home, String date, String status) {
            this.opponent = opponent;
            this.home = home;
            this.date = date;
            this.status = status;
        }

        public String getOpponent() {
            return opponent;
        }

        public boolean isHome() {
            return home;
        }

        public String getDate() {
            return date;
        }

        public String getStatus() {
            return status;
        }

        public boolean isFinished() {
            return status.equals("complete");
        }

        /** "Sun, Dec 13", or the raw date if it can't be read. */
        public String getDayLabel() {
            try {
                return LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US));
            } catch (Exception exception) {
                return date;
            }
        }
    }

    private final int week;
    private final Map<String, Game> games;
    private final Set<String> scheduledTeams;
    /** Games for the weeks after this one: week -> team -> game. Used for the playoff schedule. */
    private final Map<Integer, Map<String, Game>> laterGames;
    private final String[] teams;
    private final double[][] allowedPerGame;
    private final double[] leagueAverage;

    /**
     * @param week           the week being played now
     * @param games          each team's game this week, keyed by team abbreviation
     * @param scheduledTeams every team that appears anywhere in the season's schedule
     * @param allowedTotals  team abbreviation -> total points allowed to each position
     * @param allowedGames   team abbreviation -> games played by that defense
     */
    public Matchups(int week, Map<String, Game> games, Set<String> scheduledTeams,
            Map<String, double[]> allowedTotals, Map<String, Integer> allowedGames) {
        this(week, games, scheduledTeams, allowedTotals, allowedGames, Map.of());
    }

    /** Same as above, plus the games for the weeks after this one. */
    public Matchups(int week, Map<String, Game> games, Set<String> scheduledTeams,
            Map<String, double[]> allowedTotals, Map<String, Integer> allowedGames,
            Map<Integer, Map<String, Game>> laterGames) {
        this.week = week;
        this.laterGames = new HashMap<>(laterGames);
        this.games = new HashMap<>(games);
        this.scheduledTeams = new HashSet<>(scheduledTeams);
        List<String> teamList = new ArrayList<>(allowedTotals.keySet());
        Collections.sort(teamList);
        teams = teamList.toArray(new String[0]);
        allowedPerGame = new double[teams.length][POSITIONS.length];
        leagueAverage = new double[POSITIONS.length];
        for (int row = 0; row < teams.length; row++) {
            double[] totals = allowedTotals.get(teams[row]);
            int played = Math.max(1, allowedGames.getOrDefault(teams[row], 1));
            for (int col = 0; col < POSITIONS.length; col++) {
                allowedPerGame[row][col] = totals[col] / played;
            }
        }
        // Column averages: the league-wide points allowed to each position.
        for (int col = 0; col < POSITIONS.length; col++) {
            double total = 0.0;
            for (int row = 0; row < teams.length; row++) {
                total += allowedPerGame[row][col];
            }
            leagueAverage[col] = teams.length == 0 ? 0.0 : total / teams.length;
        }
    }

    /** No schedule or defense data (sample mode or a failed download). */
    public static Matchups empty(int week) {
        return new Matchups(week, Map.of(), Set.of(), Map.of(), Map.of());
    }

    public int getWeek() {
        return week;
    }

    public boolean hasSchedule() {
        return !games.isEmpty();
    }

    public boolean hasDefenseData() {
        return teams.length > 0;
    }

    /** This week's game for a team, or null if it's on bye or unknown. */
    public Game getGame(String team) {
        return games.get(team);
    }

    public boolean isOnBye(String team) {
        return hasSchedule() && scheduledTeams.contains(team) && !games.containsKey(team);
    }

    // ---- Any week (this week or a later one) ----------------------------------------

    /** True when we have the schedule for that week. */
    public boolean hasSchedule(int forWeek) {
        return forWeek == week ? hasSchedule() : laterGames.containsKey(forWeek) && !laterGames.get(forWeek).isEmpty();
    }

    /** A team's game in a given week, or null if it's on bye or unknown. */
    public Game getGame(String team, int forWeek) {
        if (forWeek == week) {
            return games.get(team);
        }
        Map<String, Game> weekGames = laterGames.get(forWeek);
        return weekGames == null ? null : weekGames.get(team);
    }

    public boolean isOnBye(String team, int forWeek) {
        return hasSchedule(forWeek) && scheduledTeams.contains(team) && getGame(team, forWeek) == null;
    }

    /** The matchup multiplier for a player in a given week (1.0 when unknown). */
    public double getMatchupFactorInWeek(Player player, int forWeek) {
        Game game = getGame(player.getTeam(), forWeek);
        if (game == null) {
            return 1.0;
        }
        double average = getLeagueAverage(player.getPosition());
        double allowed = getAllowedPerGame(game.getOpponent(), player.getPosition());
        if (average <= 0.0 || allowed <= 0.0) {
            return 1.0;
        }
        return Math.max(1.0 - MAX_SWING, Math.min(1.0 + MAX_SWING, allowed / average));
    }

    public int getTeamCount() {
        return teams.length;
    }

    public double getAllowedPerGame(String team, String position) {
        int row = teamIndex(team);
        int col = positionIndex(position);
        return row < 0 || col < 0 ? 0.0 : allowedPerGame[row][col];
    }

    public double getLeagueAverage(String position) {
        int col = positionIndex(position);
        return col < 0 ? 0.0 : leagueAverage[col];
    }

    /** 1 = this defense gives up the most points to the position (the best matchup). */
    public int getAllowedRank(String team, String position) {
        int row = teamIndex(team);
        int col = positionIndex(position);
        if (row < 0 || col < 0) {
            return 0;
        }
        int rank = 1;
        for (int other = 0; other < teams.length; other++) {
            if (allowedPerGame[other][col] > allowedPerGame[row][col]) {
                rank++;
            }
        }
        return rank;
    }

    /**
     * How much this week's opponent should raise or lower a player's projection: the points the
     * opponent allows to his position divided by the league average, kept within plus or minus 25%.
     * 1.0 means no change (also used when there's no game or no data).
     */
    public double getMatchupFactor(Player player) {
        Game game = games.get(player.getTeam());
        if (game == null) {
            return 1.0;
        }
        double average = getLeagueAverage(player.getPosition());
        double allowed = getAllowedPerGame(game.getOpponent(), player.getPosition());
        if (average <= 0.0 || allowed <= 0.0) {
            return 1.0;
        }
        return Math.max(1.0 - MAX_SWING, Math.min(1.0 + MAX_SWING, allowed / average));
    }

    /** "great", "good", "average", "tough", or "very tough" from the opponent's rank. */
    public String getGrade(String opponent, String position) {
        int rank = getAllowedRank(opponent, position);
        if (rank <= 0) {
            return "unknown";
        }
        double share = (double) rank / teams.length;
        if (share <= 0.19) {
            return "great";
        }
        if (share <= 0.38) {
            return "good";
        }
        if (share <= 0.63) {
            return "average";
        }
        if (share <= 0.82) {
            return "tough";
        }
        return "very tough";
    }

    private int teamIndex(String team) {
        for (int row = 0; row < teams.length; row++) {
            if (teams[row].equals(team)) {
                return row;
            }
        }
        return -1;
    }

    private static int positionIndex(String position) {
        for (int col = 0; col < POSITIONS.length; col++) {
            if (POSITIONS[col].equals(position)) {
                return col;
            }
        }
        return -1;
    }
}
