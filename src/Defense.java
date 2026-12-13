/** A whole team's defense and special teams, stored under the team's abbreviation. */
public class Defense extends Player {
    public Defense(
            String id, String name, String team, String injuryStatus, int yearsExperience,
            double games,
            double standard, double halfPpr, double ppr, double receptions,
            double rushAttempts, double targets, double passAttempts, double touchdowns,
            double turnovers, double recentPoints, double recentGames, double recentReceptions,
            double opportunity,
            boolean recentAvailable) {
        super(id, name, team, "DEF", injuryStatus, yearsExperience, games, standard, halfPpr, ppr,
                receptions, rushAttempts, targets, passAttempts, touchdowns, turnovers,
                recentPoints, recentGames, recentReceptions, opportunity, recentAvailable);
    }

    /** Defenses score about 4-10 points a game, so each point is worth more rating. */
    @Override
    protected double getPointsScale() {
        return 7.4;
    }

    @Override
    public double getPositionAdjustment() {
        return 0.0;
    }

    /** Defensive scoring swings a lot with turnovers and touchdowns. */
    @Override
    public double getPositionVolatility() {
        return 72.0;
    }

    @Override
    public String getOpportunityLabel() {
        return "Sacks + takeaways";
    }

    /** A defense isn't a rookie, whatever its listed experience. */
    @Override
    public boolean isRookie() {
        return false;
    }

    /** Defenses are easy to stream week to week, so only top units add trade value. */
    @Override
    public double getReplacementRating() {
        return 65.0;
    }
}
