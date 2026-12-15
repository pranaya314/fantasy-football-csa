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
    /** This week's games and defenses, for projections. Empty means "no matchup data". */
    private final Matchups matchups;
    /** The person's own roster from the My roster tab (may be empty). */
    private final ArrayList<Player> roster;

    public Trade(List<Player> give, List<Player> get, ScoringFormat format) {
        this(give, get, format, Matchups.empty(1), List.of());
    }

    /** A trade judged against this week's matchups and the person's own roster. */
    public Trade(List<Player> give, List<Player> get, ScoringFormat format, Matchups matchups, List<Player> roster) {
        this.give = new ArrayList<>(give);
        this.get = new ArrayList<>(get);
        this.format = format;
        this.matchups = matchups;
        this.roster = new ArrayList<>(roster);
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

    /** The verdict comes from the overall trade score, so the two always agree. */
    public String getVerdict() {
        if (!isComplete()) {
            return "INCOMPLETE";
        }
        double score = getScore();
        if (score >= 62) {
            return "CLEAR WIN";
        }
        if (score >= 55) {
            return "SLIGHT WIN";
        }
        if (score > 45) {
            return "FAIR TRADE";
        }
        if (score > 38) {
            return "SLIGHT LOSS";
        }
        return "CLEAR LOSS";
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

    // ---- Trade score out of 100 -------------------------------------------------------
    // Each category is scored 0-100 from your side of the deal: 50 means even, above 50 favors
    // you, below 50 favors the other team. The overall score is a weighted average.
    // Weights follow a redraft trade model: what players will score matters most, then how the
    // trade fits your team, then season value, form, health, and consistency.
    public static final String[] CATEGORIES = {
        "Projected points", "Roster fit", "Player value", "Recent form", "Health", "Consistency"};
    public static final double[] WEIGHTS = {0.25, 0.25, 0.20, 0.10, 0.10, 0.10};

    /** Without a roster there is no roster fit to score, so its weight goes to the others. */
    public boolean hasRoster() {
        return !roster.isEmpty();
    }

    /** This week's projection for a player (season, recent form, matchup; 0 if he can't play). */
    public double projection(Player player) {
        return StartSitAdvisor.projectPoints(player, format, matchups);
    }

    /**
     * Projected points: this week's projections on each side. Extra players count less
     * (100%, 50%, 25%, ...), because only starters score, so two-for-one deals aren't
     * judged by simply adding players up.
     */
    public double getProjectionScore() {
        return compare(depthWeighted(get), depthWeighted(give));
    }

    /** Your best lineup's projected points this week, with the roster you'd have. */
    public double lineupPoints(List<Player> team) {
        double total = 0.0;
        for (StartSitCall call : StartSitAdvisor.buildLineup(team, format, java.util.Map.of(), matchups)) {
            if (!call.getCall().equals("BENCH") && call.getPlayer() != null) {
                total += call.getProjected();
            }
        }
        return round(total);
    }

    public double getLineupBefore() {
        return hasRoster() ? lineupPoints(roster) : 0.0;
    }

    public double getLineupAfter() {
        return hasRoster() ? lineupPoints(rosterAfter()) : 0.0;
    }

    /** Your roster after the trade: the players you give leave, the players you get arrive. */
    public List<Player> rosterAfter() {
        ArrayList<Player> after = new ArrayList<>(roster);
        after.removeAll(give);
        for (Player player : get) {
            if (!after.contains(player)) {
                after.add(player);
            }
        }
        return after;
    }

    /** Roster fit: how many projected points your starting lineup gains or loses (10 points = 75). */
    public double getRosterFitScore() {
        if (!hasRoster()) {
            return 50.0;
        }
        return clamp(50.0 + 2.5 * (getLineupAfter() - getLineupBefore()));
    }

    /**
     * 50 when both sides are equal; each 10% that one side is ahead moves the score 7.5 points
     * toward that side (so being ahead by half or more is 12.5 or 87.5 and beyond).
     */
    private static double compare(double coming, double going) {
        double bigger = Math.max(coming, going);
        if (bigger <= 0.0) {
            return 50.0;
        }
        return clamp(50.0 + 75.0 * (coming - going) / bigger);
    }

    /** Only starters score, so a side's 2nd, 3rd and 4th players count for less. */
    private static final double[] DEPTH_WEIGHTS = {1.0, 0.3, 0.15, 0.05};

    private double depthWeighted(List<Player> side) {
        ArrayList<Double> points = new ArrayList<>();
        for (Player player : side) {
            points.add(projection(player));
        }
        points.sort(java.util.Collections.reverseOrder());
        double total = 0.0;
        for (int i = 0; i < points.size(); i++) {
            total += DEPTH_WEIGHTS[Math.min(i, DEPTH_WEIGHTS.length - 1)] * points.get(i);
        }
        return total;
    }

    /** Player value: your share of the total trade value. */
    public double getValueScore() {
        return compare(getGetValue(), getGiveValue());
    }

    /** Recent form: are the players you get scoring more lately than the ones you give? */
    public double getFormScore() {
        double change = weightedMomentum(get) - weightedMomentum(give);
        return clamp(50.0 + change * 5.0);
    }

    /** Health: injured players you get count against you; injured players you give count for you. */
    public double getHealthScore() {
        double total = Math.max(1.0, getGiveValue() + getGetValue());
        double hurtComing = 0.0;
        double hurtGoing = 0.0;
        for (Player player : get) {
            if (player.isUnavailable()) {
                hurtComing += Math.max(10.0, tradeValue(player, format));
            }
        }
        for (Player player : give) {
            if (player.isUnavailable()) {
                hurtGoing += Math.max(10.0, tradeValue(player, format));
            }
        }
        return clamp(50.0 + 50.0 * (hurtGoing - hurtComing) / total);
    }

    /** Consistency: steadier weekly scorers (lower volatility) coming in score higher. */
    public double getConsistencyScore() {
        double change = weightedVolatility(give) - weightedVolatility(get);
        return clamp(50.0 + change * 0.8);
    }

    public double[] getCategoryScores() {
        return new double[] {getProjectionScore(), getRosterFitScore(), getValueScore(),
            getFormScore(), getHealthScore(), getConsistencyScore()};
    }

    /** The weight each category really gets: roster fit's share is spread out when there's no roster. */
    public double[] getEffectiveWeights() {
        double[] weights = WEIGHTS.clone();
        if (!hasRoster()) {
            double spare = weights[1];
            weights[1] = 0.0;
            for (int i = 0; i < weights.length; i++) {
                if (i != 1) {
                    weights[i] += spare * WEIGHTS[i] / (1.0 - WEIGHTS[1]);
                }
            }
        }
        return weights;
    }

    /** The overall trade score out of 100 (50 = even). */
    public double getScore() {
        if (!isComplete()) {
            return 0.0;
        }
        double[] scores = getCategoryScores();
        double[] weights = getEffectiveWeights();
        double total = 0.0;
        for (int i = 0; i < scores.length; i++) {
            total += scores[i] * weights[i];
        }
        return Math.round(total);
    }

    /** A short label for the overall score. */
    public String getScoreLabel() {
        double score = getScore();
        if (score >= 70) {
            return "Strong trade for you";
        }
        if (score >= 55) {
            return "Good trade for you";
        }
        if (score >= 45) {
            return "Even trade";
        }
        if (score >= 30) {
            return "Risky for you";
        }
        return "Bad trade for you";
    }

    /** Average momentum on one side, weighted so the players who matter most count most. */
    private double weightedMomentum(List<Player> side) {
        double sum = 0.0;
        double weights = 0.0;
        for (Player player : side) {
            double weight = tradeValue(player, format) + 1.0;
            sum += weight * (player.hasRecentData() ? player.getMomentumDifference(format) : 0.0);
            weights += weight;
        }
        return weights == 0.0 ? 0.0 : sum / weights;
    }

    private double weightedVolatility(List<Player> side) {
        double sum = 0.0;
        double weights = 0.0;
        for (Player player : side) {
            double weight = tradeValue(player, format) + 1.0;
            sum += weight * player.getVolatilityScore();
            weights += weight;
        }
        return weights == 0.0 ? 0.0 : sum / weights;
    }

    private static double clamp(double score) {
        return round(Math.max(0.0, Math.min(100.0, score)));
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

        // 1. Your team: how your starting lineup changes (the question managers care about most).
        if (hasRoster()) {
            double before = getLineupBefore();
            double after = getLineupAfter();
            double change = round(after - before);
            reasons.add("Your best starting lineup goes from " + before + " to " + after
                    + " projected points this week (" + signed(change) + ").");
            List<StartSitCall> afterLineup = StartSitAdvisor.buildLineup(rosterAfter(), format, java.util.Map.of(), matchups);
            for (Player player : get) {
                if (projection(player) > 0.0 && benched(player, afterLineup)) {
                    reasons.add(player.getName() + " would sit on your bench behind your current "
                            + player.getPosition() + "s, so he adds depth more than points right now.");
                }
            }
            String newHole = newEmptySlot(afterLineup);
            if (newHole != null) {
                reasons.add("After this trade you'd have nobody to start at " + newHole
                        + ". You'd need a pickup from the Waiver wire.");
            }
        } else {
            reasons.add("Add your team on the My roster tab and this will also show how the trade "
                    + "changes your starting lineup.");
        }

        // 2. This week's projected points (season, recent form, and matchup).
        double coming = round(sumProjection(get));
        double going = round(sumProjection(give));
        reasons.add("This week the players you get are projected for " + coming
                + " points, and the players you give for " + going + "."
                + (get.size() != give.size() ? " Extra players count less, since only starters score." : ""));

        // 3. Season-long value.
        double giveValue = getGiveValue();
        double getValue = getGetValue();
        if (giveValue == 0.0 && getValue == 0.0) {
            reasons.add("Over the season, every player here rates like a waiver-wire pickup, so neither side gains much.");
        } else if (Math.abs(getValue - giveValue) <= FAIR_MARGIN * Math.max(giveValue, getValue)) {
            reasons.add("Over the whole season, both sides are worth about the same (" + giveValue
                    + " vs " + getValue + " trade value).");
        } else if (getValue > giveValue) {
            reasons.add("Over the whole season you get more value: " + getValue + " trade value coming in vs "
                    + giveValue + " going out.");
        } else {
            reasons.add("Over the whole season you give more value: " + giveValue + " trade value going out vs "
                    + getValue + " coming in.");
        }

        // 4. Stars win fantasy matchups, because only starters score.
        Player best = bestPlayer();
        if (best.getRating(format) >= 70.0) {
            boolean youGetHim = get.contains(best);
            String star = best.getName() + " (rated " + best.getRating(format) + ")";
            if (!youGetHim && verdict.endsWith("WIN")) {
                reasons.add("You give up the best player in the deal, " + star
                        + ", but what you get back is worth more to your team.");
            } else if (youGetHim && verdict.endsWith("LOSS")) {
                reasons.add("You get the best player in the deal, " + star
                        + ", but you give up too much to get him.");
            } else {
                reasons.add((youGetHim ? "You get" : "You give up") + " the best player in the deal, "
                        + star + ". " + starLine(youGetHim));
            }
        }

        // 5. Injuries: the rating counts the season, but he can't help you this week.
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

        // 6. Hot and cold players (at most two lines, so the list stays short).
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

        // 7. Roster spots.
        int extra = get.size() - give.size();
        if (extra > 0) {
            reasons.add("You get " + get.size() + " players for " + give.size()
                    + ", so you'd have to drop " + extra + (extra == 1 ? " player" : " players")
                    + " to make room.");
        } else if (extra < 0) {
            reasons.add("You give " + give.size() + " players for " + get.size() + ", which frees up "
                    + (-extra) + " roster spot" + (extra == -1 ? "" : "s") + " to fill from waivers.");
        }

        // 8. Positions changing hands (the lineup lines above already cover this when there's a roster).
        String gives = positions(give);
        String gets = positions(get);
        if (!hasRoster() && !gives.equals(gets)) {
            reasons.add("You trade away " + gives + " and get " + gets
                    + " back. Make sure you still have enough players to start at each position.");
        }

        // 9. A warning when the trade looks good but carries a real risk.
        if (verdict.endsWith("WIN") && getHealthScore() <= 30.0) {
            reasons.add("Careful: the trade looks good, but you'd be taking on injured players.");
        } else if (verdict.endsWith("WIN") && getFormScore() <= 30.0) {
            reasons.add("Careful: the trade looks good, but the players you get have been cold lately.");
        }

        // 10. Bottom line.
        String hole = hasRoster() ? newEmptySlot(StartSitAdvisor.buildLineup(rosterAfter(), format, java.util.Map.of(), matchups)) : null;
        if (verdict.endsWith("WIN") && hole != null) {
            reasons.add("Bottom line: this makes your team better, but pick up a " + hole + " right away.");
        } else if (verdict.endsWith("WIN")) {
            reasons.add(verdict.equals("CLEAR WIN")
                    ? "Bottom line: this makes your team better. Say yes."
                    : "Bottom line: a small upgrade. Worth it, especially if it fills a need.");
        } else if (verdict.equals("FAIR TRADE")) {
            reasons.add("Bottom line: an even trade. Say yes if it fills a position you're thin at; otherwise there's no need.");
        } else {
            reasons.add(verdict.equals("CLEAR LOSS")
                    ? "Bottom line: you'd be giving away too much. Say no, or ask for more back."
                    : "Bottom line: you'd lose a little. Only do it if you badly need what you're getting.");
        }
        return reasons;
    }

    private double sumProjection(List<Player> side) {
        double total = 0.0;
        for (Player player : side) {
            total += projection(player);
        }
        return total;
    }

    private static boolean benched(Player player, List<StartSitCall> lineup) {
        for (StartSitCall call : lineup) {
            if (call.getPlayer() == player) {
                return call.getCall().equals("BENCH");
            }
        }
        return true;
    }

    /** A lineup slot that's filled now but would be empty after the trade, or null. */
    private String newEmptySlot(List<StartSitCall> afterLineup) {
        List<StartSitCall> beforeLineup = StartSitAdvisor.buildLineup(roster, format, java.util.Map.of(), matchups);
        for (int i = 0; i < StartSitAdvisor.LINEUP_SLOTS.length; i++) {
            boolean emptyBefore = beforeLineup.get(i).getPlayer() == null;
            boolean emptyAfter = afterLineup.get(i).getPlayer() == null;
            if (emptyAfter && !emptyBefore) {
                return StartSitAdvisor.LINEUP_SLOTS[i];
            }
        }
        return null;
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
