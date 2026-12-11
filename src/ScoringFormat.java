public enum ScoringFormat {
    STANDARD(0.0),
    HALF_PPR(0.5),
    FULL_PPR(1.0),
    PPR(1.0);

    private final double receptionPoints;

    ScoringFormat(double receptionPoints) {
        this.receptionPoints = receptionPoints;
    }

    public double getReceptionPoints() {
        return receptionPoints;
    }

    public static ScoringFormat from(String value) {
        if (value == null) {
            return HALF_PPR;
        }
        try {
            return ScoringFormat.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException exception) {
            return HALF_PPR;
        }
    }
}
