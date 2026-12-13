public class Quarterback extends Player {
    public Quarterback(
            String id, String name, String team, String injuryStatus, int yearsExperience,
            double games,
            double standard, double halfPpr, double ppr, double receptions,
            double rushAttempts, double targets, double passAttempts, double touchdowns,
            double turnovers, double recentPoints, double recentGames, double recentReceptions,
            double opportunity,
            boolean recentAvailable) {
        super(id, name, team, "QB", injuryStatus, yearsExperience, games, standard, halfPpr, ppr,
                receptions, rushAttempts, targets, passAttempts, touchdowns, turnovers,
                recentPoints, recentGames, recentReceptions, opportunity, recentAvailable);
    }

    @Override
    public double getPositionAdjustment() {
        double rushingPerGame = getGames() > 0.0 ? getRushingAttempts() / getGames() : 0.0;
        return 2.0 + Math.min(5.0, rushingPerGame * 0.8);
    }

    @Override
    public double getPositionVolatility() {
        return Math.min(100.0, 40.0 + getTurnovers() * 1.2);
    }

    @Override
    public String getOpportunityLabel() {
        return "Pass + rush attempts";
    }

    /** Most leagues start one QB, so a solid starter is usually on waivers. */
    @Override
    public double getReplacementRating() {
        return 60.0;
    }
}
