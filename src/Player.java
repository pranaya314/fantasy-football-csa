public abstract class Player implements Comparable<Player> {
    private final String id;
    private final String name;
    private final String team;
    private final String position;
    private final String injuryStatus;
    private final int yearsExperience;
    private final double games;
    private final double seasonPointsStandard;
    private final double seasonPointsHalfPpr;
    private final double seasonPointsPpr;
    private final double receptions;
    private final double rushingAttempts;
    private final double targets;
    private final double passingAttempts;
    private final double touchdowns;
    private final double turnovers;
    private final double recentPoints;
    private final double recentGames;
    private final double recentReceptions;
    private final double opportunity;
    private final boolean recentAvailable;
    private WeeklyLog weeklyLog = new WeeklyLog(0);
    /** Rank at his position in each scoring format (1 = best, 0 = unranked). */
    private final java.util.EnumMap<ScoringFormat, Integer> positionRanks = new java.util.EnumMap<>(ScoringFormat.class);

    /** With at least this many games, volatility comes from real week-to-week swings. */
    public static final int MIN_GAMES_FOR_WEEKLY_VOLATILITY = 4;

    protected Player(
            String id,
            String name,
            String team,
            String position,
            String injuryStatus,
            int yearsExperience,
            double games,
            double seasonPointsStandard,
            double seasonPointsHalfPpr,
            double seasonPointsPpr,
            double receptions,
            double rushingAttempts,
            double targets,
            double passingAttempts,
            double touchdowns,
            double turnovers,
            double recentPoints,
            double recentGames,
            double recentReceptions,
            double opportunity,
            boolean recentAvailable) {
        this.id = id;
        this.name = name;
        this.team = team;
        this.position = position;
        this.injuryStatus = injuryStatus;
        this.yearsExperience = yearsExperience;
        this.games = games;
        this.seasonPointsStandard = seasonPointsStandard;
        this.seasonPointsHalfPpr = seasonPointsHalfPpr;
        this.seasonPointsPpr = seasonPointsPpr;
        this.receptions = receptions;
        this.rushingAttempts = rushingAttempts;
        this.targets = targets;
        this.passingAttempts = passingAttempts;
        this.touchdowns = touchdowns;
        this.turnovers = turnovers;
        this.recentPoints = recentPoints;
        this.recentGames = recentGames;
        this.recentReceptions = recentReceptions;
        this.opportunity = opportunity;
        this.recentAvailable = recentAvailable;
    }

    public abstract double getPositionAdjustment();

    /** Each position's estimate of volatility, used until there are enough weekly games. */
    public abstract double getPositionVolatility();

    /** What counts as an opportunity for this position, e.g. "Targets" or "Kick attempts". */
    public abstract String getOpportunityLabel();

    /**
     * How many rating points one fantasy point per game is worth. Kickers and defenses
     * score fewer points than other positions, so they override this with a bigger scale.
     */
    protected double getPointsScale() {
        return 3.35;
    }

    /**
     * The rating of a player you could pick up off waivers at this position. Trade value only
     * counts rating above this level. Positions that are easy to replace override it.
     */
    public double getReplacementRating() {
        return 35.0;
    }

    /**
     * 0-100: how much this player's scoring jumps around from week to week.
     * With enough games it uses the real weekly swings (standard deviation relative to the
     * average); otherwise it falls back to the position's estimate.
     */
    public double getVolatilityScore() {
        if (!hasWeeklyVolatility()) {
            return getPositionVolatility();
        }
        double average = weeklyLog.getAverage(ScoringFormat.HALF_PPR);
        double swing = weeklyLog.getStandardDeviation(ScoringFormat.HALF_PPR);
        double relativeSwing = swing / Math.max(1.0, average);
        return round(Math.max(10.0, Math.min(100.0, relativeSwing * 90.0)));
    }

    public boolean hasWeeklyVolatility() {
        return weeklyLog.getGamesPlayed() >= MIN_GAMES_FOR_WEEKLY_VOLATILITY;
    }

    public WeeklyLog getWeeklyLog() {
        return weeklyLog;
    }

    public void setWeeklyLog(WeeklyLog weeklyLog) {
        this.weeklyLog = weeklyLog;
    }

    /** ESPN experts' rank at his position for this week (1 = best, 0 = no ESPN ranking). */
    private final java.util.EnumMap<ScoringFormat, Integer> expertRanks = new java.util.EnumMap<>(ScoringFormat.class);

    public int getExpertRank(ScoringFormat format) {
        return expertRanks.getOrDefault(format, 0);
    }

    public void setExpertRank(ScoringFormat format, int rank) {
        expertRanks.put(format, rank);
    }

    public int getPositionRank(ScoringFormat format) {
        return positionRanks.getOrDefault(format, 0);
    }

    public void setPositionRank(ScoringFormat format, int rank) {
        positionRanks.put(format, rank);
    }

    public double getSeasonPoints(ScoringFormat format) {
        if (format == ScoringFormat.STANDARD) {
            return seasonPointsStandard;
        }
        if (format == ScoringFormat.PPR || format == ScoringFormat.FULL_PPR) {
            return seasonPointsPpr;
        }
        return seasonPointsHalfPpr;
    }

    public double getSeasonPointsPerGame(ScoringFormat format) {
        return games > 0 ? getSeasonPoints(format) / games : 0.0;
    }

    public double getRecentPointsPerGame(ScoringFormat format) {
        if (!recentAvailable || recentGames <= 0) {
            return getSeasonPointsPerGame(format);
        }
        double pprAdjustment = recentReceptions * (format.getReceptionPoints() - 0.5);
        double recentAdjusted = recentPoints + pprAdjustment;
        return recentAdjusted / recentGames;
    }

    public double getFantasyPointsPerGame(ScoringFormat format) {
        return getSeasonPointsPerGame(format);
    }

    public double getRating(ScoringFormat format) {
        double pointsPerGame = getFantasyPointsPerGame(format);
        double score = Math.min(78.0, pointsPerGame * getPointsScale());
        score += Math.min(10.0, Math.sqrt(Math.max(0.0, opportunity)) * 0.85);
        score += getPositionAdjustment();

        if (recentAvailable) {
            double momentum = getRecentPointsPerGame(format) - getSeasonPointsPerGame(format);
            score += Math.max(-8.0, Math.min(8.0, momentum * 1.15));
        }

        double tdRate = touchdowns / Math.max(1.0, opportunity);
        score -= Math.max(0.0, tdRate - 0.12) * 24.0;
        score -= Math.min(7.0, turnovers * 0.22);
        return round(Math.max(0.0, Math.min(99.9, score)));
    }

    public double getFloorRating(ScoringFormat format) {
        return round(Math.max(0.0, getRating(format) * (1.0 - getVolatilityScore() / 155.0)));
    }

    public double getCeilingRating(ScoringFormat format) {
        double rating = getRating(format);
        return round(Math.min(99.9, rating + (99.9 - rating) * getVolatilityScore() / 130.0));
    }

    /**
     * True when this week's injury report says he won't play: Out, IR, Doubtful, PUP, Suspended,
     * and so on. Healthy players and Questionable players can still play.
     * The injury report is downloaded again on every data refresh, so when a player is
     * activated, this turns false and his normal verdict comes back on its own.
     */
    public boolean isUnavailable() {
        return !injuryStatus.isEmpty() && !injuryStatus.equalsIgnoreCase("Questionable");
    }

    public String getVerdict(ScoringFormat format) {
        // The rating measures the season; the verdict is about this week, so an injured
        // star keeps his rating but isn't told to start.
        if (isUnavailable()) {
            return "OUT THIS WEEK";
        }
        double rating = getRating(format);
        if (rating >= 83.0) {
            return "MUST START";
        }
        if (rating >= 70.0) {
            return "LOCKED IN";
        }
        if (recentAvailable && getRecentPointsPerGame(format) > getSeasonPointsPerGame(format) * 1.15) {
            return "BREAKOUT SURGE";
        }
        if (rating >= 52.0 && getVolatilityScore() >= 65.0) {
            return "HIGH-RISK FLEX";
        }
        if (rating >= 52.0) {
            return "STEADY FLEX";
        }
        return "BENCH / SELL";
    }

    public String getScoutTakeaway(ScoringFormat format) {
        if (isUnavailable()) {
            return "Listed as " + injuryStatus + ", so he isn't expected to play this week. "
                    + "His rating still reflects his season.";
        }
        double season = getSeasonPointsPerGame(format);
        double recent = getRecentPointsPerGame(format);
        if (recentAvailable && recent > season * 1.15) {
            return "Recent production is climbing above the season pace.";
        }
        if (recentAvailable && recent < season * 0.80) {
            return "Recent production has cooled; weigh the dip against the full-season role.";
        }
        if (opportunity >= 100.0) {
            return "A steady workload gives this player a reliable weekly path to points.";
        }
        if (getVolatilityScore() >= 65.0) {
            return "The upside is real, but weekly scoring can swing sharply.";
        }
        if (season <= 0.0) {
            return "There is not enough season production yet to make a confident call.";
        }
        return "Season-long production and workload point to a dependable role.";
    }

    public String getMarketMomentum(ScoringFormat format) {
        if (!recentAvailable) {
            return "FLAT";
        }
        double difference = getRecentPointsPerGame(format) - getSeasonPointsPerGame(format);
        if (difference >= 2.0) {
            return "RISING";
        }
        if (difference <= -2.0) {
            return "FALLING";
        }
        return "FLAT";
    }

    public double getMomentumDifference(ScoringFormat format) {
        return round(getRecentPointsPerGame(format) - getSeasonPointsPerGame(format));
    }

    public double getSeasonPpg(ScoringFormat format) {
        return round(getSeasonPointsPerGame(format));
    }

    public double getRecentPpg(ScoringFormat format) {
        return round(getRecentPointsPerGame(format));
    }

    public boolean hasRecentData() {
        return recentAvailable;
    }

    public double getOpportunity() {
        return opportunity;
    }

    public double getReceptions() {
        return receptions;
    }

    public double getTurnovers() {
        return turnovers;
    }

    public double getTouchdowns() {
        return touchdowns;
    }

    public double getRushingAttempts() {
        return rushingAttempts;
    }

    public double getTargets() {
        return targets;
    }

    public double getPassingAttempts() {
        return passingAttempts;
    }

    public double getGames() {
        return games;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTeam() {
        return team;
    }

    public String getPosition() {
        return position;
    }

    public String getInjuryStatus() {
        return injuryStatus;
    }

    public int getYearsExperience() {
        return yearsExperience;
    }

    public boolean isRookie() {
        return yearsExperience >= 0 && yearsExperience <= 1;
    }

    @Override
    public int compareTo(Player other) {
        return Double.compare(other.getRating(ScoringFormat.HALF_PPR), getRating(ScoringFormat.HALF_PPR));
    }

    protected static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
