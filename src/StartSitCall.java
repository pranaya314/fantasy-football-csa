/** One start/sit decision: which lineup slot, which player, the call, and why. */
public class StartSitCall {
    private final String slot;
    private final Player player;
    private final String call;
    private final double projected;
    private final String explanation;

    /**
     * @param slot        lineup slot such as "QB" or "FLEX", or "BENCH"
     * @param player      the player, or null for a slot with nobody healthy to fill it
     * @param call        START, BENCH, SIT, or EMPTY
     * @param projected   projected fantasy points this week
     * @param explanation the reasons, in plain English
     */
    public StartSitCall(String slot, Player player, String call, double projected, String explanation) {
        this.slot = slot;
        this.player = player;
        this.call = call;
        this.projected = projected;
        this.explanation = explanation;
    }

    public String getSlot() {
        return slot;
    }

    public Player getPlayer() {
        return player;
    }

    public String getCall() {
        return call;
    }

    public double getProjected() {
        return projected;
    }

    public String getExplanation() {
        return explanation;
    }
}
