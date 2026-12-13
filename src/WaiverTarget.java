/**
 * A player who is trending on the waiver wire: lots of Sleeper managers added them recently.
 *
 * A WaiverTarget "has a" Player (composition) plus how many times that player was added.
 * It compares the crowd's interest with the player's rating to say whether the pickup is
 * backed by real production or is mostly hype.
 */
public class WaiverTarget implements Comparable<WaiverTarget> {
    /** A rating this high is weekly-starter production (about 12+ points per game). */
    public static final double PRIORITY_RATING = 52.0;
    /** A rating this high is useful bench depth (about 9+ points per game). */
    public static final double SOLID_RATING = 38.0;

    public static final String PRIORITY_ADD = "PRIORITY ADD";
    public static final String SOLID_PICKUP = "SOLID PICKUP";
    public static final String HYPE_CHECK = "HYPE CHECK";

    private final Player player;
    private final int adds;

    public WaiverTarget(Player player, int adds) {
        this.player = player;
        this.adds = adds;
    }

    public Player getPlayer() {
        return player;
    }

    public int getAdds() {
        return adds;
    }

    public String getPickupVerdict(ScoringFormat format) {
        if (player.getGames() <= 0.0) {
            return HYPE_CHECK;
        }
        double rating = player.getRating(format);
        if (rating >= PRIORITY_RATING) {
            return PRIORITY_ADD;
        }
        if (rating >= SOLID_RATING || player.getMarketMomentum(format).equals("RISING")) {
            return SOLID_PICKUP;
        }
        return HYPE_CHECK;
    }

    public String getPickupNote(ScoringFormat format) {
        String injury = player.getInjuryStatus();
        if (!injury.isEmpty() && !injury.equalsIgnoreCase("Questionable")) {
            return "Listed as " + injury + ". Check the injury news before you spend a claim.";
        }
        if (player.getGames() <= 0.0) {
            return "No production yet this season. Managers are betting on a new role.";
        }
        String verdict = getPickupVerdict(format);
        if (verdict.equals(PRIORITY_ADD)) {
            return "The production backs up the buzz. This is starter-level scoring.";
        }
        if (verdict.equals(SOLID_PICKUP) && player.getMarketMomentum(format).equals("RISING")) {
            return "Scoring is up " + player.getMomentumDifference(format)
                    + " points per game over the last three weeks. A smart bench add.";
        }
        if (verdict.equals(SOLID_PICKUP)) {
            return "Useful depth. The rating supports a bench spot, not a lineup lock.";
        }
        return "The crowd is ahead of the stats. Usually a role or injury change; "
                + "add only if you have a spare roster spot.";
    }

    /** Most-added players come first. */
    @Override
    public int compareTo(WaiverTarget other) {
        return Integer.compare(other.adds, adds);
    }
}
