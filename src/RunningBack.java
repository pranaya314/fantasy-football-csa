public class RunningBack extends Player {
    public RunningBack(
            String id, String name, String team, String injuryStatus, int yearsExperience,
            double games,
            double standard, double halfPpr, double ppr, double receptions,
            double rushAttempts, double targets, double passAttempts, double touchdowns,
            double turnovers, double recentPoints, double recentGames, double recentReceptions,
            double opportunity,
            boolean recentAvailable) {
        super(id, name, team, "RB", injuryStatus, yearsExperience, games, standard, halfPpr, ppr,
                receptions, rushAttempts, targets, passAttempts, touchdowns, turnovers,
                recentPoints, recentGames, recentReceptions, opportunity, recentAvailable);
    }

    @Override
    public double getPositionAdjustment() {
        return Math.min(5.0, getOpportunity() * 0.018);
    }

    @Override
    public double getPositionVolatility() {
        return Math.max(20.0, Math.min(95.0, 66.0 - getOpportunity() * 0.18));
    }

    @Override
    public String getOpportunityLabel() {
        return "Carries + targets";
    }
}
