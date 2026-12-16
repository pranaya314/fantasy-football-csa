import java.util.ArrayList;
import java.util.List;

/**
 * Your roster's schedule for the fantasy playoffs (Weeks 15-17 in most leagues).
 *
 * For every player and every playoff week it works out the opponent, how good the matchup is
 * (from how many points that defense gives up to his position), and a projection. The results
 * are kept in a 2D array: cells[player][week].
 */
public class PlayoffSchedule {
    public static final int FIRST_PLAYOFF_WEEK = 15;
    public static final int LAST_PLAYOFF_WEEK = 17;
    public static final int LAST_REGULAR_WEEK = 18;

    /** One player's game in one week. */
    public static class Cell {
        private final int week;
        private final String opponent;
        private final boolean home;
        private final boolean bye;
        private final String grade;
        private final double projected;

        public Cell(int week, String opponent, boolean home, boolean bye, String grade, double projected) {
            this.week = week;
            this.opponent = opponent;
            this.home = home;
            this.bye = bye;
            this.grade = grade;
            this.projected = projected;
        }

        public int getWeek() {
            return week;
        }

        public String getOpponent() {
            return opponent;
        }

        public boolean isHome() {
            return home;
        }

        public boolean isBye() {
            return bye;
        }

        /** "great", "good", "average", "tough", "very tough", "bye", or "unknown". */
        public String getGrade() {
            return grade;
        }

        public double getProjected() {
            return projected;
        }
    }

    private final List<Player> players;
    private final int[] weeks;
    private final Cell[][] cells;
    private final ScoringFormat format;

    public PlayoffSchedule(List<Player> roster, ScoringFormat format, Matchups matchups) {
        this.players = new ArrayList<>(roster);
        this.format = format;
        this.weeks = playoffWeeks(matchups.getWeek());
        this.cells = new Cell[players.size()][weeks.length];
        for (int row = 0; row < players.size(); row++) {
            Player player = players.get(row);
            for (int col = 0; col < weeks.length; col++) {
                cells[row][col] = buildCell(player, weeks[col], matchups);
            }
        }
    }

    /**
     * The weeks to show: the rest of the playoffs (Weeks 15-17). Before Week 15 that's all three;
     * after Week 17 it's whatever is left of the season.
     */
    public static int[] playoffWeeks(int currentWeek) {
        int start = Math.max(currentWeek, FIRST_PLAYOFF_WEEK);
        int end = currentWeek > LAST_PLAYOFF_WEEK ? LAST_REGULAR_WEEK : LAST_PLAYOFF_WEEK;
        if (start > end) {
            return new int[] {currentWeek};
        }
        int[] result = new int[end - start + 1];
        for (int i = 0; i < result.length; i++) {
            result[i] = start + i;
        }
        return result;
    }

    private Cell buildCell(Player player, int week, Matchups matchups) {
        if (matchups.isOnBye(player.getTeam(), week)) {
            return new Cell(week, "", false, true, "bye", 0.0);
        }
        Matchups.Game game = matchups.getGame(player.getTeam(), week);
        if (game == null) {
            return new Cell(week, "", false, false, "unknown",
                    round(StartSitAdvisor.baseProjection(player, format)));
        }
        // Injuries are only known for this week; later weeks assume he's back.
        boolean outNow = week == matchups.getWeek() && player.isUnavailable();
        double projected = outNow ? 0.0
                : StartSitAdvisor.baseProjection(player, format) * matchups.getMatchupFactorInWeek(player, week);
        return new Cell(week, game.getOpponent(), game.isHome(), false,
                matchups.getGrade(game.getOpponent(), player.getPosition()), round(projected));
    }

    public List<Player> getPlayers() {
        return players;
    }

    public int[] getWeeks() {
        return weeks.clone();
    }

    public Cell getCell(int playerIndex, int weekIndex) {
        return cells[playerIndex][weekIndex];
    }

    /** Points for a grade: great +2, good +1, average 0, tough -1, very tough -2. */
    public static int gradePoints(String grade) {
        switch (grade) {
            case "great": return 2;
            case "good": return 1;
            case "tough": return -1;
            case "very tough": return -2;
            default: return 0;
        }
    }

    /** "Great", "Good", "Mixed", "Tough" or "Very tough": a player's whole playoff schedule. */
    public String getOutlook(int playerIndex) {
        int total = 0;
        int games = 0;
        for (int col = 0; col < weeks.length; col++) {
            Cell cell = cells[playerIndex][col];
            if (!cell.isBye() && !cell.getGrade().equals("unknown")) {
                total += gradePoints(cell.getGrade());
                games++;
            }
        }
        if (games == 0) {
            return "Unknown";
        }
        double average = (double) total / games;
        if (average >= 1.25) {
            return "Great";
        }
        if (average >= 0.5) {
            return "Good";
        }
        if (average > -0.5) {
            return "Mixed";
        }
        if (average > -1.25) {
            return "Tough";
        }
        return "Very tough";
    }

    /**
     * Your best lineup's projection in one playoff week: fills each lineup slot with the
     * highest-projected player who fits it that week.
     */
    public double getLineupProjection(int weekIndex) {
        boolean[] used = new boolean[players.size()];
        double total = 0.0;
        for (String slot : StartSitAdvisor.LINEUP_SLOTS) {
            int best = -1;
            for (int row = 0; row < players.size(); row++) {
                if (!used[row] && StartSitAdvisor.fitsSlot(players.get(row), slot)
                        && cells[row][weekIndex].getProjected() > 0.0
                        && (best < 0 || cells[row][weekIndex].getProjected() > cells[best][weekIndex].getProjected())) {
                    best = row;
                }
            }
            if (best >= 0) {
                used[best] = true;
                total += cells[best][weekIndex].getProjected();
            }
        }
        return round(total);
    }

    /** Plain-English notes: who has the best and toughest schedules, and any byes. */
    public List<String> getNotes() {
        ArrayList<String> notes = new ArrayList<>();
        if (players.isEmpty()) {
            return notes;
        }
        boolean anyKnown = false;
        for (int row = 0; row < players.size(); row++) {
            anyKnown = anyKnown || !getOutlook(row).equals("Unknown");
        }
        if (!anyKnown) {
            notes.add("Matchups for these weeks aren't available right now. Try again in a minute.");
            return notes;
        }
        ArrayList<String> great = new ArrayList<>();
        ArrayList<String> tough = new ArrayList<>();
        for (int row = 0; row < players.size(); row++) {
            String outlook = getOutlook(row);
            if (outlook.equals("Great")) {
                great.add(players.get(row).getName());
            } else if (outlook.equals("Tough") || outlook.equals("Very tough")) {
                tough.add(players.get(row).getName());
            }
            for (int col = 0; col < weeks.length; col++) {
                if (cells[row][col].isBye()) {
                    notes.add(players.get(row).getName() + " is on bye in Week " + weeks[col]
                            + ", so plan a replacement for that week.");
                }
            }
        }
        if (!great.isEmpty()) {
            notes.add(0, "Best playoff schedules: " + String.join(", ", great)
                    + ". Lean on them and avoid trading them away.");
        }
        if (!tough.isEmpty()) {
            notes.add("Toughest playoff schedules: " + String.join(", ", tough)
                    + ". If they're borderline starters, consider a pickup or trade with easier matchups.");
        }
        if (notes.isEmpty()) {
            notes.add("No byes and no extreme matchups: your playoff schedule is about average.");
        }
        return notes;
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
