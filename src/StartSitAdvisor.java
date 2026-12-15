import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decides who to start this week, and explains why.
 *
 * A player's weekly projection is 70% his season average and 30% his last three weeks, so one
 * bad game can't sink him, then it's raised or lowered (by up to 25%) for how many fantasy points
 * this week's opponent gives up to his position. Players on bye or ruled out project for zero.
 */
public class StartSitAdvisor {
    /** A standard one-QB lineup. FLEX can be a running back, wide receiver, or tight end. */
    public static final String[] LINEUP_SLOTS = {"QB", "RB", "RB", "WR", "WR", "TE", "FLEX", "K", "DEF"};
    public static final int MAX_ROSTER = 20;
    public static final double SEASON_WEIGHT = 0.7;

    private StartSitAdvisor() {
    }

    // ---- Projection -----------------------------------------------------------------

    /** The projection before the matchup: 70% season average, 30% last three weeks. */
    public static double baseProjection(Player player, ScoringFormat format) {
        if (player.getGames() <= 0.0) {
            return 0.0;
        }
        double season = player.getSeasonPointsPerGame(format);
        if (!player.hasRecentData()) {
            return round(season);
        }
        return round(SEASON_WEIGHT * season + (1.0 - SEASON_WEIGHT) * player.getRecentPointsPerGame(format));
    }

    /** This week's projection: the base projection times the matchup. Zero if he can't play. */
    public static double projectPoints(Player player, ScoringFormat format, Matchups matchups) {
        if (!canPlay(player, matchups)) {
            return 0.0;
        }
        return round(baseProjection(player, format) * matchups.getMatchupFactor(player));
    }

    /** Anything other than healthy or Questionable means he isn't expected to play. */
    public static boolean isUnavailable(Player player) {
        String status = player.getInjuryStatus();
        return !status.isEmpty() && !status.equalsIgnoreCase("Questionable");
    }

    public static boolean canPlay(Player player, Matchups matchups) {
        return !isUnavailable(player) && !matchups.isOnBye(player.getTeam());
    }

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

    /** Each available player's rank at his position by this week's projection (1 = best). */
    public static Map<String, Integer> weeklyRanks(List<Player> players, ScoringFormat format, Matchups matchups) {
        ArrayList<Player> playing = new ArrayList<>();
        for (Player player : players) {
            if (player.getGames() > 0.0 && canPlay(player, matchups)) {
                playing.add(player);
            }
        }
        playing.sort(Comparator.comparingDouble((Player player) -> projectPoints(player, format, matchups)).reversed());
        Map<String, Integer> ranks = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (Player player : playing) {
            ranks.put(player.getId(), counts.merge(player.getPosition(), 1, Integer::sum));
        }
        return ranks;
    }

    // ---- One player: start or sit? --------------------------------------------------

    /**
     * MUST START, START, BORDERLINE, or SIT. A player in the top half of his position on the
     * season is never told to sit unless he's hurt or on bye.
     */
    public static String verdict(Player player, Map<String, Integer> seasonRanks,
            Map<String, Integer> weekRanks, Matchups matchups) {
        if (!canPlay(player, matchups) || player.getGames() <= 0.0) {
            return "SIT";
        }
        int tier = starterTier(player.getPosition());
        int weekRank = weekRanks.getOrDefault(player.getId(), 0);
        int seasonRank = seasonRanks.getOrDefault(player.getId(), 0);
        boolean star = seasonRank > 0 && seasonRank <= tier / 2;
        if (weekRank > 0 && weekRank <= (tier + 1) / 2) {
            return "MUST START";
        }
        if (star || (weekRank > 0 && weekRank <= tier)) {
            return "START";
        }
        if (weekRank > 0 && weekRank <= tier * 3 / 2) {
            return "BORDERLINE";
        }
        return "SIT";
    }

    public static StartSitCall advise(Player player, ScoringFormat format, Map<String, Integer> seasonRanks,
            Map<String, Integer> weekRanks, Matchups matchups) {
        String call = verdict(player, seasonRanks, weekRanks, matchups);
        String name = shortName(player);
        StringBuilder text = new StringBuilder();
        if (matchups.isOnBye(player.getTeam())) {
            text.append("Sit ").append(name).append(": ").append(player.getTeam()).append(" is on bye this week.");
            return new StartSitCall(player.getPosition(), player, call, 0.0, text.toString());
        }
        if (isUnavailable(player)) {
            text.append("Sit ").append(name).append(": listed as ").append(player.getInjuryStatus())
                    .append(player.getInjuryStatus().equalsIgnoreCase("Doubtful")
                            ? " and unlikely to play." : ", so " + (isTeam(player) ? "they aren't" : "he isn't")
                            + " expected to play.");
            text.append(gameSentence(player, matchups));
            return new StartSitCall(player.getPosition(), player, call, 0.0, text.toString());
        }
        if (player.getGames() <= 0.0) {
            text.append("Sit ").append(name).append(": no games played this season, so there's no production to go on.");
            return new StartSitCall(player.getPosition(), player, call, 0.0, text.toString());
        }

        String position = player.getPosition();
        boolean flexPosition = fitsSlot(player, "FLEX");
        if (call.equals("MUST START")) {
            text.append("Must start ").append(name).append(" this week.");
        } else if (call.equals("START")) {
            text.append("Start ").append(name).append(" this week.");
        } else if (call.equals("BORDERLINE")) {
            text.append(capitalize(name)).append(" is a borderline start: ")
                    .append(flexPosition ? "fine as a FLEX, but start a better option if you have one."
                            : "start " + (isTeam(player) ? "them" : "him") + " only if you don't have a better " + position + ".");
        } else {
            text.append("Sit ").append(name).append(" this week if you have a better option.");
        }
        text.append(gameSentence(player, matchups));
        text.append(matchupSentence(player, matchups));
        text.append(' ').append(projectionSentence(player, format, matchups));
        text.append(weekRankSentence(player, weekRanks));
        text.append(expertRankSentence(player, format));
        text.append(seasonRankSentence(player, seasonRanks));
        text.append(roughStretchSentence(player, format, seasonRanks));
        text.append(consistencySentence(player, format));
        if (player.getInjuryStatus().equalsIgnoreCase("Questionable")) {
            text.append(" Listed as Questionable, so check the injury report before kickoff.");
        }
        return new StartSitCall(position, player, call, projectPoints(player, format, matchups), text.toString());
    }

    // ---- Your lineup ----------------------------------------------------------------

    public static boolean fitsSlot(Player player, String slot) {
        if (slot.equals("FLEX")) {
            String position = player.getPosition();
            return position.equals("RB") || position.equals("WR") || position.equals("TE");
        }
        return player.getPosition().equals(slot);
    }

    /**
     * Fills the lineup slots in order with the best available player for each (by this week's
     * projection, matchup included), then benches everyone else. Starters come first, in slot
     * order, followed by the bench.
     */
    public static List<StartSitCall> buildLineup(List<Player> roster, ScoringFormat format,
            Map<String, Integer> seasonRanks, Matchups matchups) {
        ArrayList<Player> available = new ArrayList<>();
        for (Player player : roster) {
            if (canPlay(player, matchups)) {
                available.add(player);
            }
        }
        available.sort(byProjection(format, matchups));

        Player[] starters = new Player[LINEUP_SLOTS.length];
        ArrayList<Player> used = new ArrayList<>();
        for (int i = 0; i < LINEUP_SLOTS.length; i++) {
            for (Player player : available) {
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
                calls.add(new StartSitCall(slot, null, "EMPTY", 0.0, "Nobody on your roster can play "
                        + (slot.equals("FLEX") ? "RB, WR, or TE for FLEX" : slot)
                        + " this week. Check the Waiver wire tab for a pickup."));
                continue;
            }
            Player alternative = null;
            for (Player player : available) {
                if (!used.contains(player) && fitsSlot(player, slot)) {
                    alternative = player;
                    break;
                }
            }
            calls.add(new StartSitCall(slot, starter, "START", projectPoints(starter, format, matchups),
                    lineupStartText(starter, slot, alternative, format, seasonRanks, matchups)));
        }

        ArrayList<Player> bench = new ArrayList<>(roster);
        bench.removeAll(used);
        bench.sort(byProjection(format, matchups));
        for (Player player : bench) {
            calls.add(new StartSitCall("BENCH", player, "BENCH", projectPoints(player, format, matchups),
                    lineupBenchText(player, starters, format, seasonRanks, matchups)));
        }
        return calls;
    }

    // ---- League-wide: who to start --------------------------------------------------

    /**
     * Players worth starting this week: first sleepers (ranked below starter level on the season
     * but projected inside it this week), then starters with a great matchup.
     */
    public static List<StartSitCall> weeklyStarts(List<Player> players, ScoringFormat format,
            Map<String, Integer> seasonRanks, Map<String, Integer> weekRanks, Matchups matchups, int limit) {
        ArrayList<Player> sleepers = new ArrayList<>();
        ArrayList<Player> greatMatchups = new ArrayList<>();
        for (Player player : players) {
            if (!canPlay(player, matchups) || player.getGames() < 4) {
                continue;
            }
            int tier = starterTier(player.getPosition());
            int seasonRank = seasonRanks.getOrDefault(player.getId(), 0);
            int weekRank = weekRanks.getOrDefault(player.getId(), 0);
            if (seasonRank > tier && weekRank > 0 && weekRank <= tier) {
                sleepers.add(player);
            } else if (seasonRank > 0 && seasonRank <= tier && hasGreatMatchup(player, matchups)) {
                greatMatchups.add(player);
            }
        }
        sleepers.sort(Comparator.comparingInt((Player player) ->
                seasonRanks.getOrDefault(player.getId(), 0) - weekRanks.getOrDefault(player.getId(), 0)).reversed());
        greatMatchups.sort(Comparator.comparingDouble(matchups::getMatchupFactor).reversed());

        ArrayList<StartSitCall> calls = new ArrayList<>();
        for (Player player : sleepers) {
            if (calls.size() >= limit) {
                break;
            }
            calls.add(new StartSitCall(player.getPosition(), player, "SLEEPER",
                    projectPoints(player, format, matchups), sleeperText(player, format, seasonRanks, weekRanks, matchups)));
        }
        for (Player player : greatMatchups) {
            if (calls.size() >= limit) {
                break;
            }
            calls.add(new StartSitCall(player.getPosition(), player, "GREAT MATCHUP",
                    projectPoints(player, format, matchups), greatMatchupText(player, format, weekRanks, matchups)));
        }
        return calls;
    }

    private static boolean hasGreatMatchup(Player player, Matchups matchups) {
        Matchups.Game game = matchups.getGame(player.getTeam());
        return game != null && matchups.getGrade(game.getOpponent(), player.getPosition()).equals("great");
    }

    // ---- Explanations ---------------------------------------------------------------

    private static String lineupStartText(Player player, String slot, Player alternative, ScoringFormat format,
            Map<String, Integer> seasonRanks, Matchups matchups) {
        double projected = projectPoints(player, format, matchups);
        StringBuilder text = new StringBuilder("Start " + shortName(player) + ". Projected for " + projected + " points");
        if (alternative == null) {
            text.append(", and you don't have another ").append(slot.equals("FLEX") ? "RB, WR, or TE" : slot)
                    .append(" who can play this week.");
        } else {
            text.append(", ahead of ").append(alternative.getName()).append(" (")
                    .append(projectPoints(alternative, format, matchups)).append(") for your ")
                    .append(slot.equals("FLEX") ? "FLEX" : slot).append(" spot.");
        }
        text.append(gameSentence(player, matchups));
        text.append(matchupSentence(player, matchups));
        text.append(expertRankSentence(player, format));
        text.append(seasonRankSentence(player, seasonRanks));
        text.append(formSentence(player, format));
        text.append(consistencySentence(player, format));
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

    private static String lineupBenchText(Player player, Player[] starters, ScoringFormat format,
            Map<String, Integer> seasonRanks, Matchups matchups) {
        String name = shortName(player);
        if (matchups.isOnBye(player.getTeam())) {
            return "Bench " + name + ": " + player.getTeam() + " is on bye this week.";
        }
        if (isUnavailable(player)) {
            return "Bench " + name + ": listed as " + player.getInjuryStatus() + ", so "
                    + (isTeam(player) ? "they aren't" : "he isn't") + " expected to play this week.";
        }
        if (player.getGames() <= 0.0) {
            return "Bench " + name + ": no games played yet this season, so there's no production to trust.";
        }
        Player rival = null;
        String rivalSlot = "";
        for (int i = 0; i < LINEUP_SLOTS.length; i++) {
            Player starter = starters[i];
            if (starter != null && fitsSlot(player, LINEUP_SLOTS[i]) && (rival == null
                    || projectPoints(starter, format, matchups) < projectPoints(rival, format, matchups))) {
                rival = starter;
                rivalSlot = LINEUP_SLOTS[i];
            }
        }
        StringBuilder text = new StringBuilder("Bench " + name + " this week. Projected for "
                + projectPoints(player, format, matchups) + " points");
        if (rival != null) {
            text.append(", behind ").append(rival.getName()).append(" (").append(projectPoints(rival, format, matchups))
                    .append(") at ").append(rivalSlot).append('.');
        } else {
            text.append(", but your lineup has no open spot for a ").append(player.getPosition()).append('.');
        }
        text.append(gameSentence(player, matchups));
        text.append(matchupSentence(player, matchups));
        text.append(seasonRankSentence(player, seasonRanks));
        return text.toString();
    }

    private static String sleeperText(Player player, ScoringFormat format, Map<String, Integer> seasonRanks,
            Map<String, Integer> weekRanks, Matchups matchups) {
        StringBuilder text = new StringBuilder(player.getName() + (isTeam(player) ? " rank " : " ranks ")
                + rankLabel(player, seasonRanks) + " on the season but project" + (isTeam(player) ? "" : "s") + " as " + player.getPosition() + weekRanks.getOrDefault(player.getId(), 0)
                + " this week.");
        text.append(gameSentence(player, matchups));
        text.append(matchupSentence(player, matchups));
        text.append(formSentence(player, format));
        text.append(' ').append(projectionSentence(player, format, matchups));
        text.append(" Worth starting ").append(fitsSlot(player, "FLEX") ? "at " + player.getPosition() + " or FLEX"
                : "at " + player.getPosition()).append(" over a starter with a worse matchup.");
        return text.toString();
    }

    private static String greatMatchupText(Player player, ScoringFormat format, Map<String, Integer> weekRanks,
            Matchups matchups) {
        StringBuilder text = new StringBuilder(player.getName() + (isTeam(player) ? " get" : " gets")
                + " a great matchup this week.");
        text.append(gameSentence(player, matchups));
        text.append(matchupSentence(player, matchups));
        text.append(' ').append(projectionSentence(player, format, matchups));
        text.append(weekRankSentence(player, weekRanks));
        return text.toString();
    }

    /** " CIN plays at PIT on Sun, Dec 13." */
    private static String gameSentence(Player player, Matchups matchups) {
        Matchups.Game game = matchups.getGame(player.getTeam());
        if (game == null) {
            return "";
        }
        String text = " " + player.getTeam() + (game.isHome() ? " hosts " : " plays at ") + game.getOpponent()
                + " on " + game.getDayLabel() + ".";
        if (game.isFinished()) {
            text += " That game has already been played.";
        }
        return text;
    }

    /** " PIT allows 21.3 fantasy points per game to WRs, the 8th-fewest (league average 24.0). ..." */
    private static String matchupSentence(Player player, Matchups matchups) {
        Matchups.Game game = matchups.getGame(player.getTeam());
        if (game == null || !matchups.hasDefenseData()) {
            return "";
        }
        String opponent = game.getOpponent();
        String position = player.getPosition();
        int rank = matchups.getAllowedRank(opponent, position);
        if (rank <= 0) {
            return "";
        }
        int teams = matchups.getTeamCount();
        double allowed = round(matchups.getAllowedPerGame(opponent, position));
        double average = round(matchups.getLeagueAverage(position));
        String grade = matchups.getGrade(opponent, position);
        String standing;
        if (rank == 1) {
            standing = "the most in the league";
        } else if (rank == teams) {
            standing = "the fewest in the league";
        } else if (rank <= (teams + 1) / 2) {
            standing = "the " + ordinal(rank) + "-most";
        } else {
            standing = "the " + ordinal(teams - rank + 1) + "-fewest";
        }
        String who = isTeam(player)
                ? " " + opponent + "'s offense gives up " + allowed + " fantasy points per game to opposing defenses"
                : " " + opponent + " allows " + allowed + " fantasy points per game to " + plural(position);
        int percent = (int) Math.round((matchups.getMatchupFactor(player) - 1.0) * 100.0);
        String effect = percent > 0 ? ", so the projection goes up " + percent + "%."
                : percent < 0 ? ", so the projection comes down " + (-percent) + "%." : ".";
        return who + ", " + standing + " (league average " + average + "). That's " + article(grade) + " "
                + grade + " matchup" + effect;
    }

    private static String projectionSentence(Player player, ScoringFormat format, Matchups matchups) {
        double projected = projectPoints(player, format, matchups);
        double season = player.getSeasonPpg(format);
        String matchup = matchups.getGame(player.getTeam()) != null && matchups.hasDefenseData()
                ? ", then adjusted for the matchup." : ".";
        if (!player.hasRecentData()) {
            return "Projected for " + projected + " points, from a " + season + " season average" + matchup;
        }
        return "Projected for " + projected + " points: " + season + " per game this season and "
                + player.getRecentPpg(format) + " over the last three weeks, with the season counting 70%" + matchup;
    }

    private static String weekRankSentence(Player player, Map<String, Integer> weekRanks) {
        int rank = weekRanks.getOrDefault(player.getId(), 0);
        if (rank <= 0) {
            return "";
        }
        return " That's " + player.getPosition() + rank + " among this week's projections, and about "
                + starterTier(player.getPosition()) + " " + plural(player.getPosition())
                + " start in a 12-team league.";
    }

    /** " ESPN's experts rank him WR9 for this week." (only with ESPN stats) */
    private static String expertRankSentence(Player player, ScoringFormat format) {
        int rank = player.getExpertRank(format);
        if (rank <= 0) {
            return "";
        }
        return " ESPN's experts rank " + (isTeam(player) ? "them " : "him ") + player.getPosition() + rank
                + " for this week.";
    }

    private static String seasonRankSentence(Player player, Map<String, Integer> seasonRanks) {
        String label = rankLabel(player, seasonRanks);
        return label.isEmpty() ? "" : " Season rank: " + label + ".";
    }

    /** Explains that a few bad weeks don't sink a player who's been good all season. */
    private static String roughStretchSentence(Player player, ScoringFormat format, Map<String, Integer> seasonRanks) {
        int seasonRank = seasonRanks.getOrDefault(player.getId(), 0);
        if (!player.hasRecentData() || seasonRank <= 0 || seasonRank > starterTier(player.getPosition())) {
            return "";
        }
        double recent = player.getRecentPpg(format);
        double season = player.getSeasonPpg(format);
        if (recent > season - 2.0) {
            return "";
        }
        return " " + capitalize(possessive(player)) + " last three games (" + recent
                + " per game) were below " + possessive(player) + " season average of " + season
                + ", but a short slump doesn't outweigh a full season, so the projection leans on the season.";
    }

    private static String formSentence(Player player, ScoringFormat format) {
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
            return " Recent games (" + recent + " per game) have been below the season average (" + season
                    + "), but the season counts more.";
        }
        return "";
    }

    private static String consistencySentence(Player player, ScoringFormat format) {
        WeeklyLog log = player.getWeeklyLog();
        if (log.getGamesPlayed() < Player.MIN_GAMES_FOR_WEEKLY_VOLATILITY) {
            return "";
        }
        double worst = round(log.getWorstWeek(format));
        double best = round(log.getBestWeek(format));
        if (player.getVolatilityScore() < 35.0) {
            return " Weekly scoring is steady (worst week " + worst + "), so the floor is safe.";
        }
        if (player.getVolatilityScore() >= 65.0) {
            return " Scoring is boom-or-bust: weeks have ranged from " + worst + " to " + best + " points.";
        }
        return "";
    }

    // ---- Small helpers --------------------------------------------------------------

    private static Comparator<Player> byProjection(ScoringFormat format, Matchups matchups) {
        return Comparator.comparingDouble((Player player) -> projectPoints(player, format, matchups))
                .thenComparingDouble(player -> player.getFloorRating(format))
                .reversed();
    }

    static String rankLabel(Player player, Map<String, Integer> ranks) {
        int rank = ranks.getOrDefault(player.getId(), 0);
        return rank > 0 ? player.getPosition() + rank : "";
    }

    private static String plural(String position) {
        if (position.equals("K")) {
            return "kickers";
        }
        if (position.equals("DEF")) {
            return "defenses";
        }
        return position + "s";
    }

    private static String article(String word) {
        return "aeiou".indexOf(word.charAt(0)) >= 0 ? "an" : "a";
    }

    static String ordinal(int number) {
        int lastTwo = number % 100;
        if (lastTwo >= 11 && lastTwo <= 13) {
            return number + "th";
        }
        switch (number % 10) {
            case 1:
                return number + "st";
            case 2:
                return number + "nd";
            case 3:
                return number + "rd";
            default:
                return number + "th";
        }
    }

    private static boolean isTeam(Player player) {
        return player.getPosition().equals("DEF");
    }

    private static String possessive(Player player) {
        return isTeam(player) ? "their" : "his";
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** "Kessler" for a player (skipping Jr./III), "the Steelers" for a defense. */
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
