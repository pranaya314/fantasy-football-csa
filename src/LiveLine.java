import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * One player's game-day line: his fantasy points so far this week, ESPN's projection, his stats
 * in the game, and how his game stands. Points come from ESPN's PPR scoring; half PPR and
 * standard take receptions back out, like the rest of the app.
 */
public final class LiveLine {
    private final Player player;
    private final LiveGame game;
    private final boolean listedByEspn;
    private final Map<String, Double> stats;
    private final double pprPoints;
    private final double projectedPpr;
    private final double projectedReceptions;

    /**
     * @param stats ESPN's stat IDs and values for this week's game (empty if he hasn't played yet),
     *              for example "53" (receptions) = 8.0
     */
    public LiveLine(Player player, LiveGame game, boolean listedByEspn, Map<String, Double> stats,
            double pprPoints, double projectedPpr, double projectedReceptions) {
        this.player = player;
        this.game = game;
        this.listedByEspn = listedByEspn;
        this.stats = Collections.unmodifiableMap(stats);
        this.pprPoints = pprPoints;
        this.projectedPpr = projectedPpr;
        this.projectedReceptions = projectedReceptions;
    }

    public Player getPlayer() {
        return player;
    }

    public LiveGame getGame() {
        return game;
    }

    /** False when ESPN has no record of the player, so there are no live stats for him. */
    public boolean isListedByEspn() {
        return listedByEspn;
    }

    /** True once ESPN has any stats for him this week. */
    public boolean hasStats() {
        return !stats.isEmpty();
    }

    /** Fantasy points so far this week in a scoring format. */
    public double getPoints(ScoringFormat format) {
        return pprPoints - stat("53") * (1.0 - format.getReceptionPoints());
    }

    /** ESPN's projection for this week in a scoring format (0 if ESPN has none). */
    public double getProjected(ScoringFormat format) {
        return projectedPpr - projectedReceptions * (1.0 - format.getReceptionPoints());
    }

    /** A short phrase about where things stand, like "Didn't play" or "No stats yet". */
    public String getStatus() {
        if (!listedByEspn) {
            return "ESPN has no live stats for him.";
        }
        if (game.getState() == GameState.BYE) {
            return "On bye this week.";
        }
        if (hasStats()) {
            return "";
        }
        return game.getState() == GameState.FINAL ? "Didn't play." : "No stats yet.";
    }

    /**
     * His game stats as short phrases, picked for his position: for example
     * "18/27, 212 pass yds", "2 pass TD", "1 INT" for a quarterback.
     */
    public List<String> getStatLine() {
        ArrayList<String> line = new ArrayList<>();
        if (stats.isEmpty()) {
            return line;
        }
        String position = player.getPosition();
        switch (position) {
            case "QB" -> {
                line.add(whole("1") + "/" + whole("0") + ", " + whole("3") + " pass yds");
                line.add(count("4", "pass TD", "pass TD"));
                line.add(count("20", "INT", "INT"));
                addRushing(line, false);
                addIfAny(line, "25", "rush TD", "rush TD");
            }
            case "RB" -> {
                addRushing(line, true);
                addIfAny(line, "25", "rush TD", "rush TD");
                addReceiving(line);
                addIfAny(line, "43", "rec TD", "rec TD");
            }
            case "WR", "TE" -> {
                addReceiving(line);
                addIfAny(line, "43", "rec TD", "rec TD");
                addRushing(line, false);
                addIfAny(line, "25", "rush TD", "rush TD");
            }
            case "K" -> {
                line.add(whole("83") + "/" + whole("84") + " FG");
                line.add(whole("86") + "/" + whole("87") + " XP");
            }
            case "DEF" -> {
                if (stats.containsKey("120")) {
                    line.add(count("120", "pt allowed", "pts allowed"));
                }
                line.add(count("99", "sack", "sacks"));
                addIfAny(line, "95", "INT", "INT");
                addIfAny(line, "96", "fumble recovery", "fumble recoveries");
                addIfAny(line, "94", "TD", "TD");
            }
            default -> {
                // Other positions aren't part of fantasy lineups.
            }
        }
        if (!position.equals("DEF") && !position.equals("K")) {
            addIfAny(line, "72", "fumble lost", "fumbles lost");
        }
        return line;
    }

    private void addRushing(List<String> line, boolean always) {
        if (always || Math.round(stat("23")) > 0) {
            line.add(count("23", "carry", "carries") + ", " + whole("24") + " rush yds");
        }
    }

    private void addReceiving(List<String> line) {
        line.add(count("53", "catch", "catches") + " (" + whole("58") + " tgt), " + whole("42") + " yds");
    }

    private void addIfAny(List<String> line, String statId, String one, String many) {
        if (Math.round(stat(statId)) != 0) {
            line.add(count(statId, one, many));
        }
    }

    private String count(String statId, String one, String many) {
        return whole(statId) + " " + (Math.round(stat(statId)) == 1 ? one : many);
    }

    private String whole(String statId) {
        return String.valueOf(Math.round(stat(statId)));
    }

    private double stat(String statId) {
        Double value = stats.get(statId);
        return value == null ? 0.0 : value;
    }
}
