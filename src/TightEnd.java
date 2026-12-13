public class TightEnd extends Player {
    public TightEnd(
            String id, String name, String team, String injuryStatus, int yearsExperience,
            double games,
            double standard, double halfPpr, double ppr, double receptions,
            double rushAttempts, double targets, double passAttempts, double touchdowns,
            double turnovers, double recentPoints, double recentGames, double recentReceptions,
            double opportunity,
            boolean recentAvailable) {
        super(id, name, team, "TE", injuryStatus, yearsExperience, games, standard, halfPpr, ppr,
                receptions, rushAttempts, targets, passAttempts, touchdowns, turnovers,
                recentPoints, recentGames, recentReceptions, opportunity, recentAvailable);
    }

    @Override
    public double getPositionAdjustment() {
        return 4.0 + Math.min(3.0, getTargets() / Math.max(1.0, getGames()) * 0.45);
    }

    @Override
    public double getPositionVolatility() {
        return Math.max(35.0, Math.min(100.0, 88.0 - getOpportunity() * 0.13));
    }

    @Override
    public String getOpportunityLabel() {
        return "Targets";
    }
}
