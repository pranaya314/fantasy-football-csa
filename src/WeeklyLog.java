/**
 * One player's fantasy points for every week of the season, stored in a 2D array.
 *
 * Each row is a week and each column is a scoring format:
 * points[week - 1][0] = standard, [1] = half PPR, [2] = full PPR.
 * Weeks the player didn't play (bye, injury, inactive) are marked false in played[].
 */
public class WeeklyLog {
    private static final int STANDARD = 0;
    private static final int HALF_PPR = 1;
    private static final int FULL_PPR = 2;

    private final double[][] points;
    private final boolean[] played;

    public WeeklyLog(int weeks) {
        points = new double[Math.max(0, weeks)][3];
        played = new boolean[Math.max(0, weeks)];
    }

    /** Saves one week's points. Weeks outside the season are ignored. */
    public void record(int week, double standard, double halfPpr, double fullPpr) {
        if (week < 1 || week > points.length) {
            return;
        }
        points[week - 1][STANDARD] = standard;
        points[week - 1][HALF_PPR] = halfPpr;
        points[week - 1][FULL_PPR] = fullPpr;
        played[week - 1] = true;
    }

    public int getWeeks() {
        return points.length;
    }

    public boolean playedWeek(int week) {
        return week >= 1 && week <= played.length && played[week - 1];
    }

    public double getPoints(int week, ScoringFormat format) {
        if (!playedWeek(week)) {
            return 0.0;
        }
        return points[week - 1][column(format)];
    }

    public int getGamesPlayed() {
        int games = 0;
        for (boolean didPlay : played) {
            if (didPlay) {
                games++;
            }
        }
        return games;
    }

    public double getAverage(ScoringFormat format) {
        int games = getGamesPlayed();
        if (games == 0) {
            return 0.0;
        }
        int col = column(format);
        double total = 0.0;
        for (int row = 0; row < points.length; row++) {
            if (played[row]) {
                total += points[row][col];
            }
        }
        return total / games;
    }

    /** How far a typical week lands from the player's average (population standard deviation). */
    public double getStandardDeviation(ScoringFormat format) {
        int games = getGamesPlayed();
        if (games == 0) {
            return 0.0;
        }
        int col = column(format);
        double average = getAverage(format);
        double squaredDistance = 0.0;
        for (int row = 0; row < points.length; row++) {
            if (played[row]) {
                double distance = points[row][col] - average;
                squaredDistance += distance * distance;
            }
        }
        return Math.sqrt(squaredDistance / games);
    }

    public double getBestWeek(ScoringFormat format) {
        int col = column(format);
        double best = 0.0;
        boolean found = false;
        for (int row = 0; row < points.length; row++) {
            if (played[row] && (!found || points[row][col] > best)) {
                best = points[row][col];
                found = true;
            }
        }
        return best;
    }

    public double getWorstWeek(ScoringFormat format) {
        int col = column(format);
        double worst = 0.0;
        boolean found = false;
        for (int row = 0; row < points.length; row++) {
            if (played[row] && (!found || points[row][col] < worst)) {
                worst = points[row][col];
                found = true;
            }
        }
        return worst;
    }

    private static int column(ScoringFormat format) {
        if (format == ScoringFormat.STANDARD) {
            return STANDARD;
        }
        if (format == ScoringFormat.PPR || format == ScoringFormat.FULL_PPR) {
            return FULL_PPR;
        }
        return HALF_PPR;
    }
}
