import java.util.ArrayList;
import java.util.List;

/**
 * A proposed fantasy trade: the players you give and the players you get.
 *
 * Adding up ratings would say two average players beat one star, which isn't how
 * fantasy trades work. Instead each player's trade value is how far their rating is
 * above a player you could pick up off waivers at the same position, and that gap is
 * curved upward so stars count extra.
 */
public class Trade {
    public static final int MAX_PLAYERS_PER_SIDE = 4;
    /** If the two sides are within 10% of each other, the trade is fair. */
    public static final double FAIR_MARGIN = 0.10;
    /** A gap of more than 25% is a clear win or loss. */
    public static final double CLEAR_MARGIN = 0.25;

    private final ArrayList<Player> give;
    private final ArrayList<Player> get;
    private final ScoringFormat format;

    public Trade(List<Player> give, List<Player> get, ScoringFormat format) {
        this.give = new ArrayList<>(give);
        this.get = new ArrayList<>(get);
        this.format = format;
    }

    /**
     * 0 for a waiver-level player, 100 for a player rated 50 points above waiver level,
     * and more for anyone better. The 1.5 power is what makes stars worth extra.
     */
    public static double tradeValue(Player player, ScoringFormat format) {
        double aboveReplacement = player.getRating(format) - player.getReplacementRating();
        if (aboveReplacement <= 0.0) {
            return 0.0;
        }
        return Math.round(100.0 * Math.pow(aboveReplacement / 50.0, 1.5) * 10.0) / 10.0;
    }

    public List<Player> getGive() {
        return new ArrayList<>(give);
    }

    public List<Player> getGet() {
        return new ArrayList<>(get);
    }

    public double getGiveValue() {
        return totalValue(give);
    }

    public double getGetValue() {
        return totalValue(get);
    }

    public double getGiveRating() {
        return totalRating(give);
    }

    public double getGetRating() {
        return totalRating(get);
    }

    /** Positive means you come out ahead. */
    public double getValueChange() {
        return round(getGetValue() - getGiveValue());
    }

    public boolean isComplete() {
        return !give.isEmpty() && !get.isEmpty();
    }

    public String getVerdict() {
        if (!isComplete()) {
            return "INCOMPLETE";
        }
        double bigger = Math.max(getGiveValue(), getGetValue());
        double change = getValueChange();
        double margin = bigger > 0.0 ? Math.abs(change) / bigger : 0.0;
        if (margin <= FAIR_MARGIN) {
            return "FAIR TRADE";
        }
        if (change > 0.0) {
            return margin > CLEAR_MARGIN ? "CLEAR WIN" : "SLIGHT WIN";
        }
        return margin > CLEAR_MARGIN ? "CLEAR LOSS" : "SLIGHT LOSS";
    }

    public String getSummary() {
        if (!isComplete()) {
            return "Add at least one player to each side to see a verdict.";
        }
        String text;
        double change = getValueChange();
        if (getGiveValue() == 0.0 && getGetValue() == 0.0) {
            text = "None of these players rate above a typical waiver-wire pickup, so neither side gains much.";
        } else if (getVerdict().equals("FAIR TRADE")) {
            text = "The two sides are close in value, so this comes down to what your roster needs.";
        } else if (change > 0.0) {
            text = "You'd gain " + change + " trade value.";
        } else {
            text = "You'd lose " + round(-change) + " trade value.";
        }
        Player best = bestPlayer();
        text += " The best player in the deal is " + best.getName() + " ("
                + best.getRating(format) + ").";
        int extra = get.size() - give.size();
        if (extra > 0) {
            text += " You'd get " + extra + " more player" + (extra == 1 ? "" : "s")
                    + " than you give, so you'd need to drop someone to make room.";
        } else if (extra < 0) {
            text += " You'd free up " + (-extra) + " roster spot" + (extra == -1 ? "" : "s")
                    + " to fill from waivers.";
        }
        return text;
    }

    /** The highest-rated player on either side (linear search). */
    private Player bestPlayer() {
        Player best = null;
        for (Player player : give) {
            if (best == null || player.getRating(format) > best.getRating(format)) {
                best = player;
            }
        }
        for (Player player : get) {
            if (best == null || player.getRating(format) > best.getRating(format)) {
                best = player;
            }
        }
        return best;
    }

    private double totalValue(List<Player> side) {
        double total = 0.0;
        for (Player player : side) {
            total += tradeValue(player, format);
        }
        return round(total);
    }

    private double totalRating(List<Player> side) {
        double total = 0.0;
        for (Player player : side) {
            total += player.getRating(format);
        }
        return round(total);
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
