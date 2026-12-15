/** Where a player's NFL game stands right now. */
public enum GameState {
    PREGAME("Not started"),
    LIVE("Live"),
    FINAL("Final"),
    BYE("Bye week"),
    NO_GAME("No game");

    private final String label;

    GameState(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** ESPN's scoreboard state: "pre", "in", or "post". */
    public static GameState fromEspn(String state) {
        if ("in".equals(state)) {
            return LIVE;
        }
        if ("post".equals(state)) {
            return FINAL;
        }
        return PREGAME;
    }
}
