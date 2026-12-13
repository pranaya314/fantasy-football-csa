public class Kicker extends Player {
    public Kicker(
            String id, String name, String team, String injuryStatus, int yearsExperience,
            double games,
            double standard, double halfPpr, double ppr, double receptions,
            double rushAttempts, double targets, double passAttempts, double touchdowns,
            double turnovers, double recentPoints, double recentGames, double recentReceptions,
            double opportunity,
            boolean recentAvailable) {
        super(id, name, team, "K", injuryStatus, yearsExperience, games, standard, halfPpr, ppr,
                receptions, rushAttempts, targets, passAttempts, touchdowns, turnovers,
                recentPoints, recentGames, recentReceptions, opportunity, recentAvailable);
    }

    /** Kickers score about 6-11 points a game, so each point is worth more rating. */
    @Override
    protected double getPointsScale() {
        return 7.0;
    }

    @Override
    public double getPositionAdjustment() {
        return 0.0;
    }

    @Override
    public double getPositionVolatility() {
        return 50.0;
    }

    @Override
    public String getOpportunityLabel() {
        return "Kick attempts";
    }

    /** Kickers are easy to stream, so only the very best add trade value. */
    @Override
    public double getReplacementRating() {
        return 68.0;
    }
}
