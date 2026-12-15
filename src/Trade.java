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

    /** How far apart recent scoring has to be (points a game) to count as hot or cold. */
    public static final double MOMENTUM_POINTS = 3.0;

    /**
     * A short, plain-English list of reasons behind the verdict, most important first:
     * the value gap, who gets the best player, injuries, hot or cold players, roster spots,
     * position changes, and a bottom line.
     */
    public List<String> getReasons() {
        ArrayList<String> reasons = new ArrayList<>();
        if (!isComplete()) {
            reasons.add(getSummary());
            return reasons;
        }
        String verdict = getVerdict();
        double giveValue = getGiveValue();
        double getValue = getGetValue();

        // 1. The value gap, the main reason for the verdict.
        if (giveValue == 0.0 && getValue == 0.0) {
            reasons.add("Every player here rates like someone you could pick up off waivers, "
                    + "so neither side really gains anything.");
        } else if (verdict.equals("FAIR TRADE")) {
            reasons.add("Both sides are worth about the same: you give " + giveValue
                    + " trade value and get " + getValue + " back, less than 10% apart.");
        } else if (getValue > giveValue) {
            reasons.add("You get more than you give: " + getValue + " trade value coming in vs "
                    + giveValue + " going out.");
        } else {
            reasons.add("You give more than you get: " + giveValue + " trade value going out vs "
                    + getValue + " coming in.");
        }

        // 2. Stars win fantasy matchups, because only starters score.
        Player best = bestPlayer();
        if (best.getRating(format) >= 70.0) {
            boolean youGetHim = get.contains(best);
            reasons.add((youGetHim ? "You get" : "You give up") + " the best player in the deal, "
                    + best.getName() + " (rated " + best.getRating(format) + "). "
                    + starLine(youGetHim));
        }

        // 3. Injuries: the rating counts the season, but he can't help you this week.
        for (Player player : get) {
            if (player.isUnavailable()) {
                reasons.add(player.getName() + " is listed as " + player.getInjuryStatus()
                        + ", so he won't help you this week even though his season rating is good.");
            }
        }
        for (Player player : give) {
            if (player.isUnavailable()) {
                reasons.add(player.getName() + " is listed as " + player.getInjuryStatus()
                        + ", so you're trading a player who can't play right now. That's a plus for you.");
            }
        }

        // 4. Hot and cold players (at most two lines, so the list stays short).
        int before = reasons.size();
        for (Player player : get) {
            if (player.hasRecentData() && player.getMomentumDifference(format) >= MOMENTUM_POINTS) {
                reasons.add(player.getName() + " is heating up: "
                        + signed(player.getMomentumDifference(format))
                        + " points a game over his last 3 weeks compared to his season.");
            } else if (player.hasRecentData() && player.getMomentumDifference(format) <= -MOMENTUM_POINTS) {
                reasons.add(player.getName() + " has cooled off ("
                        + signed(player.getMomentumDifference(format))
                        + " points a game lately), so you may be buying at the wrong time.");
            }
        }
        for (Player player : give) {
            if (player.hasRecentData() && player.getMomentumDifference(format) <= -MOMENTUM_POINTS) {
                reasons.add("You're moving " + player.getName() + " while his scoring is dropping ("
                        + signed(player.getMomentumDifference(format)) + " points a game lately).");
            } else if (player.hasRecentData() && player.getMomentumDifference(format) >= MOMENTUM_POINTS) {
                reasons.add(player.getName() + " is heating up ("
                        + signed(player.getMomentumDifference(format))
                        + " points a game lately), so you'd be selling him at his best.");
            }
        }

        while (reasons.size() - before > 2) {
            reasons.remove(reasons.size() - 1);
        }

        // 5. Roster spots.
        int extra = get.size() - give.size();
        if (extra > 0) {
            reasons.add("You get " + get.size() + " players for " + give.size()
                    + ", so you'd have to drop " + extra + (extra == 1 ? " player" : " players")
                    + " to make room.");
        } else if (extra < 0) {
            reasons.add("You give " + give.size() + " players for " + get.size() + ", which frees up "
                    + (-extra) + " roster spot" + (extra == -1 ? "" : "s") + " to fill from waivers.");
        }

        // 6. Positions changing hands.
        String gives = positions(give);
        String gets = positions(get);
        if (!gives.equals(gets)) {
            reasons.add("You trade away " + gives + " and get " + gets
                    + " back. Make sure you still have enough players to start at each position.");
        }

        // 7. Bottom line.
        if (verdict.endsWith("WIN")) {
            reasons.add(verdict.equals("CLEAR WIN")
                    ? "Bottom line: this makes your team better. Say yes."
                    : "Bottom line: a small upgrade. Worth it, especially if it fills a need.");
        } else if (verdict.equals("FAIR TRADE")) {
            reasons.add("Bottom line: say yes if it fills a position you're thin at; otherwise there's no need.");
        } else {
            reasons.add(verdict.equals("CLEAR LOSS")
                    ? "Bottom line: you'd be giving away too much. Say no, or ask for more back."
                    : "Bottom line: you'd lose a little value. Only do it if you badly need what you're getting.");
        }
        return reasons;
    }

    /** Why the best player matters, worded for whether the trade swaps one player for several. */
    private String starLine(boolean youGetHim) {
        boolean starSideHasFewer = youGetHim ? get.size() < give.size() : give.size() < get.size();
        if (starSideHasFewer) {
            return youGetHim
                    ? "One star usually helps more than several average players, since only your starters score."
                    : "Several average players rarely make up for a star, since only your starters score.";
        }
        return youGetHim
                ? "Top players win weeks, so landing him is a big plus."
                : "Top players win weeks, so make sure you get enough back for him.";
    }

    /** "a WR" or "an RB and a QB": the positions on one side, in order. */
    private static String positions(List<Player> side) {
        ArrayList<String> words = new ArrayList<>();
        for (Player player : side) {
            String position = player.getPosition();
            String article = position.equals("RB") ? "an " : "a ";
            words.add(article + (position.equals("DEF") ? "defense" : position.equals("K") ? "kicker" : position));
        }
        java.util.Collections.sort(words);
        if (words.size() == 1) {
            return words.get(0);
        }
        return String.join(", ", words.subList(0, words.size() - 1)) + " and " + words.get(words.size() - 1);
    }

    private static String signed(double value) {
        return (value > 0 ? "+" : "") + round(value);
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
