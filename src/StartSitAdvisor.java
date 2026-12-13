import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Decides who to start and who to bench this week, and explains why.
 *
 * The weekly outlook blends recent form (60%) with the season average (40%). It uses
 * workload, week-to-week consistency, and injury reports for the explanations. It doesn't
 * know about opponents or bye weeks.
 */
public class StartSitAdvisor {
    /** A standard one-QB lineup. FLEX can be a running back, wide receiver, or tight end. */
    public static final String[] LINEUP_SLOTS = {"QB", "RB", "RB", "WR", "WR", "TE", "FLEX", "K", "DEF"};
    public static final int MAX_ROSTER = 20;
    public static final double RECENT_WEIGHT = 0.6;

    private StartSitAdvisor() {
    }

    // ---- Projection and lineup ------------------------------------------------------

    /** This week's outlook in fantasy points: 60% last three weeks, 40% season average. */
    public static double projectPoints(Player player, ScoringFormat format) {
        if (player.getGames() <= 0.0) {
            return 0.0;
        }
        double season = player.getSeasonPointsPerGame(format);
        if (!player.hasRecentData()) {
            return round(season);
        }
        return round(RECENT_WEIGHT * player.getRecentPointsPerGame(format) + (1.0 - RECENT_WEIGHT) * season);
    }

    /** Anything other than healthy or Questionable means don't start him. */
    public static boolean isUnavailable(Player player) {
        String status = player.getInjuryStatus();
        return !status.isEmpty() && !status.equalsIgnoreCase("Questionable");
    }

    public static boolean fitsSlot(Player player, String slot) {
        if (slot.equals("FLEX")) {
            String position = player.getPosition();
            return position.equals("RB") || position.equals("WR") || position.equals("TE");
        }
        return player.getPosition().equals(slot);
    }

    /**
     * Fills the lineup slots in order with the best healthy player for each, then puts
     * everyone else on the bench. Returns the starters (in slot order) followed by the bench.
     */
    public static List<StartSitCall> buildLineup(List<Player> roster, ScoringFormat format,
            Map<String, Integer> ranks) {
        ArrayList<Player> healthy = new ArrayList<>();
        for (Player player : roster) {
            if (!isUnavailable(player)) {
                healthy.add(player);
            }
        }
        healthy.sort(byOutlook(format));

        Player[] starters = new Player[LINEUP_SLOTS.length];
        ArrayList<Player> used = new ArrayList<>();
        for (int i = 0; i < LINEUP_SLOTS.length; i++) {
            for (Player player : healthy) {
                if (!used.contains(player) && fitsSlot(player, LINEUP_SLOTS[i])) {
                    starters[i] = player;
                    used.add(player);
                    break;
                }
            }
        }

        ArrayList<StartSitCall> calls = new ArrayList<>();
        for (int i = 0; i < LINEUP_SLOTS.length; i++) {
            String slot = LINEUP_SLOTS[i];
            Player starter = starters[i];
            if (starter == null) {
                calls.add(new StartSitCall(slot, null, "EMPTY", 0.0, emptySlotText(slot)));
                continue;
            }
            Player alternative = bestUnused(healthy, used, slot);
            calls.add(new StartSitCall(slot, starter, "START", projectPoints(starter, format),
                    startText(starter, slot, alternative, format, ranks)));
        }

        ArrayList<Player> bench = new ArrayList<>(roster);
        bench.removeAll(used);
        bench.sort(byOutlook(format));
        for (Player player : bench) {
            calls.add(new StartSitCall("BENCH", player, "BENCH", projectPoints(player, format),
                    benchText(player, starters, format, ranks)));
        }
        return calls;
    }

    // ---- League-wide weekly calls ---------------------------------------------------

    /** How many players at a position start in a typical 12-team league. */
    public static int starterTier(String position) {
        if (position.equals("RB")) {
            return 24;
        }
        if (position.equals("WR")) {
            return 30;
        }
        return 12;
    }

    /**
     * Players ranked below starter level on the season whose recent scoring has jumped by at
     * least two points a game. Biggest jumps first.
     */
    public static List<StartSitCall> weeklyStarts(List<Player> players, ScoringFormat format,
            Map<String, Integer> ranks, int limit) {
        ArrayList<Player> pool = new ArrayList<>();
        for (Player player : players) {
            int rank = ranks.getOrDefault(player.getId(), 0);
            int tier = starterTier(player.getPosition());
            if (rank > tier && rank <= tier * 5 / 2 && !isUnavailable(player)
                    && player.hasRecentData() && player.getGames() >= 4
                    && player.getMomentumDifference(format) >= 2.0) {
                pool.add(player);
            }
        }
        pool.sort(Comparator.comparingDouble((Player player) -> player.getMomentumDifference(format)).reversed());
        ArrayList<StartSitCall> calls = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, pool.size()); i++) {
            Player player = pool.get(i);
            calls.add(new StartSitCall(player.getPosition(), player, "START",
                    projectPoints(player, format), sleeperStartText(player, format, ranks)));
        }
        return calls;
    }

    /**
     * Starter-level players who have cooled off by at least two points a game or are listed
     * as Questionable or Doubtful. Players ruled out entirely are left off (that's not a call).
     */
    public static List<StartSitCall> weeklySits(List<Player> players, ScoringFormat format,
            Map<String, Integer> ranks, int limit) {
        ArrayList<Player> pool = new ArrayList<>();
        for (Player player : players) {
            int rank = ranks.getOrDefault(player.getId(), 0);
            String status = player.getInjuryStatus();
            boolean shaky = status.equalsIgnoreCase("Questionable") || status.equalsIgnoreCase("Doubtful");
            boolean ruledOut = isUnavailable(player) && !status.equalsIgnoreCase("Doubtful");
            if (rank >= 1 && rank <= starterTier(player.getPosition()) && !ruledOut
                    && player.hasRecentData() && player.getGames() >= 4
                    && (player.getMomentumDifference(format) <= -2.0 || shaky)) {
                pool.add(player);
            }
        }
        pool.sort(Comparator.comparingDouble((Player player) -> sitScore(player, format)).reversed());
        ArrayList<StartSitCall> calls = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, pool.size()); i++) {
            Player player = pool.get(i);
            calls.add(new StartSitCall(player.getPosition(), player, "SIT",
                    projectPoints(player, format), fadeSitText(player, format, ranks)));
        }
        return calls;
    }

    private static double sitScore(Player player, ScoringFormat format) {
        double score = -player.getMomentumDifference(format);
        if (player.getInjuryStatus().equalsIgnoreCase("Doubtful")) {
            score += 6.0;
        } else if (player.getInjuryStatus().equalsIgnoreCase("Questionable")) {
            score += 2.0;
        }
        return score;
    }

    // ---- Explanations ---------------------------------------------------------------

    private static String startText(Player player, String slot, Player alternative,
            ScoringFormat format, Map<String, Integer> ranks) {
        String name = shortName(player);
        double projected = projectPoints(player, format);
        StringBuilder text = new StringBuilder("Start " + name + ". ");
        if (alternative == null) {
            text.append("Projected for ").append(projected)
                    .append(" points, and you don't have a healthy ")
                    .append(slot.equals("FLEX") ? "RB, WR, or TE" : slot)
                    .append(" on the bench to replace ").append(isTeam(player) ? "them" : "him").append('.');
        } else {
            text.append("Projected for ").append(projected).append(" points, ahead of ")
                    .append(alternative.getName()).append(" (").append(projectPoints(alternative, format))
                    .append(") for your ").append(slot.equals("FLEX") ? "FLEX spot" : slot + " spot").append('.');
        }
        text.append(rankText(player, ranks));
        text.append(formText(player, format));
        text.append(consistencyText(player, format));
        text.append(workloadText(player));
        if (player.getInjuryStatus().equalsIgnoreCase("Questionable")) {
            text.append(" Listed as Questionable, so check the injury report before kickoff");
            text.append(alternative != null ? "; " + alternative.getName() + " is your backup plan." : ".");
        }
        boolean kickerOrDefense = player.getPosition().equals("K") || isTeam(player);
        if (projected < (kickerOrDefense ? 4.0 : 6.0)) {
            text.append(" This is a weak spot in your lineup, so check the Waiver wire tab for an upgrade.");
        }
        return text.toString();
    }

    private static String benchText(Player player, Player[] starters, ScoringFormat format,
            Map<String, Integer> ranks) {
        String name = shortName(player);
        if (isUnavailable(player)) {
            return "Bench " + name + ". Listed as " + player.getInjuryStatus() + ", so "
                    + (isTeam(player) ? "they aren't" : "he isn't") + " expected to play this week.";
        }
        if (player.getGames() <= 0.0) {
            return "Bench " + name + ". No games played yet this season, so there's no production to trust.";
        }
        // Compare with the weakest starter in a slot this player could fill.
        Player rival = null;
        String rivalSlot = "";
        for (int i = 0; i < LINEUP_SLOTS.length; i++) {
            Player starter = starters[i];
            if (starter != null && fitsSlot(player, LINEUP_SLOTS[i])
                    && (rival == null || projectPoints(starter, format) < projectPoints(rival, format))) {
                rival = starter;
                rivalSlot = LINEUP_SLOTS[i];
            }
        }
        StringBuilder text = new StringBuilder("Bench " + name + ". Projected for "
                + projectPoints(player, format) + " points");
        if (rival != null) {
            text.append(", behind ").append(rival.getName()).append(" (").append(projectPoints(rival, format))
                    .append(") at ").append(rivalSlot.equals("FLEX") ? "FLEX" : rivalSlot).append('.');
        } else {
            text.append(", but your lineup has no open spot for a ").append(player.getPosition()).append('.');
        }
        text.append(rankText(player, ranks));
        text.append(formText(player, format));
        text.append(consistencyText(player, format));
        if (rival != null && player.getCeilingRating(format) > rival.getCeilingRating(format) + 5) {
            text.append(" ").append(name).append(" has the higher ceiling, so ")
                    .append(isTeam(player) ? "they're" : "he's")
                    .append(" the swing play if you need a big week.");
        }
        return text.toString();
    }

    private static String sleeperStartText(Player player, ScoringFormat format, Map<String, Integer> ranks) {
        double recent = player.getRecentPpg(format);
        double season = player.getSeasonPpg(format);
        StringBuilder text = new StringBuilder(player.getName() + " ranks just "
                + rankLabel(player, ranks) + " on the season, but "
                + (isTeam(player) ? "they have" : "he has") + " averaged " + recent
                + " points over the last three weeks, " + round(recent - season) + " more than "
                + possessive(player) + " season pace of " + season + ". Projected for "
                + projectPoints(player, format) + " points this week.");
        text.append(workloadText(player));
        text.append(consistencyText(player, format));
        text.append(" Worth a start if you need ").append(player.getPosition().equals("RB") ? "an " : "a ")
                .append(fitsSlot(player, "FLEX") ? player.getPosition() + " or FLEX" : player.getPosition())
                .append(" this week.");
        return text.toString();
    }

    private static String fadeSitText(Player player, ScoringFormat format, Map<String, Integer> ranks) {
        double recent = player.getRecentPpg(format);
        double season = player.getSeasonPpg(format);
        double drop = round(season - recent);
        StringBuilder text = new StringBuilder(player.getName() + " is the " + rankLabel(player, ranks)
                + " on the season, but ");
        if (drop >= 2.0) {
            text.append(isTeam(player) ? "they have" : "he has").append(" averaged only ")
                    .append(recent).append(" points over the last three weeks, ").append(drop)
                    .append(" below ").append(possessive(player)).append(" season pace of ").append(season);
        } else {
            text.append(possessive(player)).append(" recent scoring (").append(recent)
                    .append(") is close to ").append(possessive(player)).append(" season pace");
        }
        String status = player.getInjuryStatus();
        if (!status.isEmpty()) {
            text.append(", and ").append(isTeam(player) ? "they're" : "he's")
                    .append(" listed as ").append(status);
        }
        text.append(". Projected for ").append(projectPoints(player, format)).append(" points this week.");
        if (player.hasWeeklyVolatility() && player.getVolatilityScore() >= 65.0) {
            text.append(consistencyText(player, format));
        }
        text.append(" If you have a healthy option who's playing well, consider benching ")
                .append(isTeam(player) ? "them" : "him").append('.');
        return text.toString();
    }

    private static String emptySlotText(String slot) {
        return "No healthy " + slotLabel(slot) + " on your roster. Check the Waiver wire tab for a pickup.";
    }

    private static String rankText(Player player, Map<String, Integer> ranks) {
        String label = rankLabel(player, ranks);
        return label.isEmpty() ? "" : " Season rank: " + label + ".";
    }

    private static String formText(Player player, ScoringFormat format) {
        if (!player.hasRecentData()) {
            return "";
        }
        double recent = player.getRecentPpg(format);
        double season = player.getSeasonPpg(format);
        double change = round(recent - season);
        String subject = isTeam(player) ? "They're" : "He's";
        if (change >= 2.0) {
            return " " + subject + " heating up: " + recent + " points per game over the last three weeks, up from "
                    + season + " on the season.";
        }
        if (change <= -2.0) {
            return " " + subject + " cooling off: " + recent + " points per game over the last three weeks, down from "
                    + season + " on the season.";
        }
        return " Recent form (" + recent + " per game over three weeks) matches the season pace (" + season + ").";
    }

    private static String consistencyText(Player player, ScoringFormat format) {
        WeeklyLog log = player.getWeeklyLog();
        if (log.getGamesPlayed() < Player.MIN_GAMES_FOR_WEEKLY_VOLATILITY) {
            return "";
        }
        double swing = round(log.getStandardDeviation(format));
        double worst = round(log.getWorstWeek(format));
        double best = round(log.getBestWeek(format));
        if (player.getVolatilityScore() < 35.0) {
            return " Weekly scoring is steady (usually within " + swing + " points of the average, worst week "
                    + worst + "), so the floor is safe.";
        }
        if (player.getVolatilityScore() >= 65.0) {
            return " Scoring is boom-or-bust: weeks have ranged from " + worst + " to " + best
                    + " points, so expect a wide range of outcomes.";
        }
        return " Weekly scores have ranged from " + worst + " to " + best + " points.";
    }

    private static String workloadText(Player player) {
        if (player.getGames() <= 0.0 || player.getOpportunity() <= 0.0) {
            return "";
        }
        return " Workload: " + round(player.getOpportunity() / player.getGames()) + " "
                + player.getOpportunityLabel().toLowerCase() + " per game.";
    }

    // ---- Small helpers --------------------------------------------------------------

    private static Comparator<Player> byOutlook(ScoringFormat format) {
        return Comparator.comparingDouble((Player player) -> projectPoints(player, format))
                .thenComparingDouble(player -> player.getFloorRating(format))
                .reversed();
    }

    private static Player bestUnused(List<Player> sortedHealthy, List<Player> used, String slot) {
        for (Player player : sortedHealthy) {
            if (!used.contains(player) && fitsSlot(player, slot)) {
                return player;
            }
        }
        return null;
    }

    static String rankLabel(Player player, Map<String, Integer> ranks) {
        int rank = ranks.getOrDefault(player.getId(), 0);
        return rank > 0 ? player.getPosition() + rank : "";
    }

    private static String slotLabel(String slot) {
        return slot.equals("FLEX") ? "RB, WR, or TE for FLEX" : slot;
    }

    private static boolean isTeam(Player player) {
        return player.getPosition().equals("DEF");
    }

    private static String possessive(Player player) {
        return isTeam(player) ? "their" : "his";
    }

    /** "Kessler" for a player (skipping Jr./III), "the Steelers" for a defense (used mid-sentence). */
    static String shortName(Player player) {
        String[] parts = player.getName().trim().split("\\s+");
        if (isTeam(player)) {
            return "the " + parts[parts.length - 1];
        }
        int last = parts.length - 1;
        while (last > 0 && parts[last].matches("(?i)(jr\\.?|sr\\.?|ii|iii|iv|v)")) {
            last--;
        }
        return parts[last];
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
