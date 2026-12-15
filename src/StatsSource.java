/** Where player stats and fantasy points come from. People pick one on the website. */
public enum StatsSource {
    SLEEPER("Sleeper"),
    ESPN("ESPN");

    private final String label;

    StatsSource(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** "espn" (any capitalization) means ESPN; anything else means Sleeper. */
    public static StatsSource from(String value) {
        return value != null && value.trim().equalsIgnoreCase("espn") ? ESPN : SLEEPER;
    }
}
