import java.util.List;
import java.util.Map;

public class ModelTests {
    public static void main(String[] args) {
        testJsonEscapesAndNestedValues();
        testJsonObjectEntries();
        testPlayerDatabaseStartsWithSampleData();
        testScoringFormatChangesReceiverRating();
        testRatingsStayWithinRange();
        testComparableSortsHighestRatingFirst();
        testWaiverVerdictsFollowProduction();
        testWaiverTargetsMatchTrendingPlayers();
        testWeeklyLogTracksEveryWeek();
        testVolatilityUsesRealWeeklySwings();
        testKickerAndDefenseRatings();
        testTradeValueRewardsStars();
        testTradeVerdicts();
        System.out.println("All Java model tests passed.");
    }

    private static void testJsonEscapesAndNestedValues() {
        Object parsed = JsonParser.parse(
                "{\"name\":\"A\\\"B\",\"active\":true,\"stats\":[1,2.5,null]}");
        Map<?, ?> object = (Map<?, ?>) parsed;
        require("A\"B".equals(object.get("name")), "JSON string escaping failed.");
        require(Boolean.TRUE.equals(object.get("active")), "JSON boolean parsing failed.");
        require(((List<?>) object.get("stats")).size() == 3, "JSON array parsing failed.");
    }

    private static void testJsonObjectEntries() {
        Map<String, Object> entries = new java.util.LinkedHashMap<>();
        JsonParser.forEachObjectEntry(
                "{\"first\":{\"value\":1},\"second\":[true,null]}",
                entries::put);
        require(entries.size() == 2, "Top-level JSON entries were not streamed.");
        require(((Map<?, ?>) entries.get("first")).get("value").equals(1.0),
                "Nested object was not parsed correctly.");
        require(((List<?>) entries.get("second")).size() == 2,
                "Nested array was not parsed correctly.");
    }

    private static void testPlayerDatabaseStartsWithSampleData() {
        PlayerDatabase database = new PlayerDatabase();
        require(database.size() > 0, "Player database should be available before live refresh.");
        require("Sample fallback".equals(database.getSource()),
                "Initial players should be identified as sample data.");
    }

    private static void testScoringFormatChangesReceiverRating() {
        Player receiver = new WideReceiver("test-wr", "Test Receiver", "TST", "", 0, 10,
                100, 105, 110, 50, 0, 60, 0, 5, 0, 30, 3, 15, 60, true);
        require(receiver.getRating(ScoringFormat.PPR) > receiver.getRating(ScoringFormat.STANDARD),
                "PPR should reward a high-reception player.");
        require(receiver.isRookie(), "A first-year player should be identified as a rookie.");
    }

    private static void testRatingsStayWithinRange() {
        Player quarterback = new Quarterback("test-qb", "Test QB", "TST", "", 0, 8,
                200, 200, 200, 0, 20, 0, 300, 20, 12, 45, 3, 0, 320, true);
        require(quarterback.getRating(ScoringFormat.PPR) >= 0.0, "Rating fell below zero.");
        require(quarterback.getRating(ScoringFormat.PPR) <= 99.9, "Rating exceeded 99.9.");
        require(quarterback.getFloorRating(ScoringFormat.PPR)
                <= quarterback.getCeilingRating(ScoringFormat.PPR), "Floor exceeded ceiling.");
    }

    private static void testComparableSortsHighestRatingFirst() {
        Player low = new RunningBack("low", "Low", "TST", "", 3, 4,
                12, 12, 12, 4, 60, 3, 0, 1, 0, 11, 3, 3, 63, true);
        Player high = new RunningBack("high", "High", "TST", "", 3, 12,
                180, 190, 200, 35, 180, 45, 0, 10, 1, 50, 3, 35, 225, true);
        require(high.compareTo(low) < 0, "Comparable should sort higher-rated players first.");
        require(!high.isRookie(), "A veteran should not be identified as a rookie.");
    }

    private static void testWaiverVerdictsFollowProduction() {
        Player strong = new WideReceiver("strong", "Strong", "TST", "", 2, 12,
                150, 180, 210, 60, 0, 90, 0, 8, 0, 45, 3, 15, 90, true);
        Player mid = new WideReceiver("mid", "Mid", "TST", "", 2, 12,
                90, 108, 126, 36, 0, 55, 0, 4, 0, 27, 3, 9, 55, true);
        Player weak = new RunningBack("weak", "Weak", "TST", "", 3, 10,
                30, 33, 36, 6, 40, 8, 0, 1, 0, 9, 3, 2, 48, true);
        Player rising = new RunningBack("rising", "Rising", "TST", "", 1, 10,
                40, 44, 48, 8, 60, 10, 0, 1, 0, 30, 3, 3, 70, true);
        Player unproven = new TightEnd("new", "Unproven", "TST", "", 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
        ScoringFormat format = ScoringFormat.HALF_PPR;
        require(new WaiverTarget(strong, 10).getPickupVerdict(format).equals(WaiverTarget.PRIORITY_ADD),
                "A 15-PPG receiver should be a priority add.");
        require(new WaiverTarget(mid, 10).getPickupVerdict(format).equals(WaiverTarget.SOLID_PICKUP),
                "A 9-PPG receiver should be a solid pickup.");
        require(new WaiverTarget(weak, 10).getPickupVerdict(format).equals(WaiverTarget.HYPE_CHECK),
                "A 3-PPG back should be a hype check.");
        require(new WaiverTarget(rising, 10).getPickupVerdict(format).equals(WaiverTarget.SOLID_PICKUP),
                "A low scorer whose recent scoring is rising should be a solid pickup.");
        require(new WaiverTarget(unproven, 10).getPickupVerdict(format).equals(WaiverTarget.HYPE_CHECK),
                "A player with no games should be a hype check.");
    }

    private static void testWaiverTargetsMatchTrendingPlayers() {
        Player first = new WideReceiver("111", "First", "TST", "", 2, 12,
                90, 108, 126, 36, 0, 55, 0, 4, 0, 27, 3, 9, 55, true);
        Player second = new RunningBack("222", "Second", "TST", "", 3, 10,
                30, 33, 36, 6, 40, 8, 0, 1, 0, 9, 3, 2, 48, true);
        Object trending = JsonParser.parse("[{\"player_id\":\"111\",\"count\":500},"
                + "{\"player_id\":\"999\",\"count\":9000},{\"player_id\":\"222\",\"count\":4200}]");
        List<WaiverTarget> targets = PlayerDatabase.buildWaiverTargets(trending, List.of(first, second));
        require(targets.size() == 2, "Players missing from the database should be skipped.");
        require(targets.get(0).getPlayer() == second && targets.get(0).getAdds() == 4200,
                "The most-added player should come first.");
    }

    private static void testWeeklyLogTracksEveryWeek() {
        WeeklyLog log = new WeeklyLog(5);
        log.record(1, 10, 12, 14);
        log.record(2, 20, 22, 24);
        log.record(4, 0, 0, 0);
        require(log.getWeeks() == 5 && log.getGamesPlayed() == 3, "Weekly log should count played weeks.");
        require(!log.playedWeek(3) && log.playedWeek(4), "Week 3 is a bye; week 4 was a zero-point game.");
        require(log.getPoints(2, ScoringFormat.PPR) == 24, "Full PPR points should come from the PPR column.");
        require(Math.abs(log.getAverage(ScoringFormat.HALF_PPR) - 34.0 / 3.0) < 1e-9,
                "Average should only count played weeks.");
        require(log.getBestWeek(ScoringFormat.STANDARD) == 20 && log.getWorstWeek(ScoringFormat.STANDARD) == 0,
                "Best and worst weeks should cover played weeks only.");
        WeeklyLog flat = new WeeklyLog(3);
        flat.record(1, 9, 9, 9);
        flat.record(2, 9, 9, 9);
        require(flat.getStandardDeviation(ScoringFormat.HALF_PPR) == 0.0, "Identical weeks have no swing.");
        log.record(9, 50, 50, 50);
        require(log.getGamesPlayed() == 3, "Weeks outside the season should be ignored.");
    }

    private static void testVolatilityUsesRealWeeklySwings() {
        Player steady = new WideReceiver("steady", "Steady", "TST", "", 3, 8,
                112, 112, 112, 40, 0, 70, 0, 4, 0, 42, 3, 15, 70, true);
        Player boomBust = new WideReceiver("boom", "Boom", "TST", "", 3, 8,
                112, 112, 112, 40, 0, 70, 0, 4, 0, 42, 3, 15, 70, true);
        WeeklyLog steadyLog = new WeeklyLog(8);
        WeeklyLog boomLog = new WeeklyLog(8);
        double[] steadyWeeks = {13, 15, 14, 12, 16, 14, 13, 15};
        double[] boomWeeks = {30, 2, 25, 4, 28, 3, 18, 2};
        for (int week = 1; week <= 8; week++) {
            steadyLog.record(week, steadyWeeks[week - 1], steadyWeeks[week - 1], steadyWeeks[week - 1]);
            boomLog.record(week, boomWeeks[week - 1], boomWeeks[week - 1], boomWeeks[week - 1]);
        }
        double positionEstimate = steady.getVolatilityScore();
        steady.setWeeklyLog(steadyLog);
        boomBust.setWeeklyLog(boomLog);
        require(steady.hasWeeklyVolatility(), "Eight games should be enough for weekly volatility.");
        require(steady.getVolatilityScore() < positionEstimate,
                "A steady scorer should be less volatile than the position estimate.");
        require(boomBust.getVolatilityScore() > steady.getVolatilityScore() + 40,
                "A boom-or-bust scorer should be far more volatile than a steady one.");
        require(steady.getVerdict(ScoringFormat.HALF_PPR).equals("STEADY FLEX"),
                "A steady 14-PPG receiver should be a steady flex, not a bench player.");

        Player rookie = new WideReceiver("new", "New", "TST", "", 0, 3,
                42, 42, 42, 15, 0, 25, 0, 1, 0, 42, 3, 15, 25, true);
        WeeklyLog shortLog = new WeeklyLog(3);
        shortLog.record(1, 20, 20, 20);
        shortLog.record(2, 2, 2, 2);
        shortLog.record(3, 20, 20, 20);
        double before = rookie.getVolatilityScore();
        rookie.setWeeklyLog(shortLog);
        require(!rookie.hasWeeklyVolatility() && rookie.getVolatilityScore() == before,
                "With fewer than four games the position estimate should be used.");
    }

    private static void testKickerAndDefenseRatings() {
        Player eliteKicker = new Kicker("k1", "Elite K", "TST", "", 4, 13,
                136.5, 136.5, 136.5, 0, 0, 0, 0, 0, 0, 31.5, 3, 0, 65, true);
        Player averageKicker = new Kicker("k2", "Average K", "TST", "", 4, 13,
                110.5, 110.5, 110.5, 0, 0, 0, 0, 0, 0, 25.5, 3, 0, 55, true);
        Player eliteDefense = new Defense("BUF", "Buffalo Bills", "BUF", "", 99, 13,
                130, 130, 130, 0, 0, 0, 0, 3, 0, 30, 3, 0, 68, true);
        require(eliteKicker.getPosition().equals("K") && eliteDefense.getPosition().equals("DEF"),
                "Kickers and defenses should report their positions.");
        require(eliteKicker.getRating(ScoringFormat.HALF_PPR) >= 70.0,
                "A 10.5-PPG kicker should be rated as a lineup lock.");
        require(eliteKicker.getRating(ScoringFormat.HALF_PPR) > averageKicker.getRating(ScoringFormat.HALF_PPR),
                "A better kicker should be rated higher.");
        require(eliteDefense.getRating(ScoringFormat.HALF_PPR) >= 70.0,
                "A 10-PPG defense should be rated as a lineup lock.");
        require(!eliteDefense.isRookie(), "A team defense is never a rookie.");
        require(eliteDefense.getOpportunityLabel().equals("Sacks + takeaways"),
                "Defenses should describe their own kind of opportunity.");
    }

    private static Player receiver(String id, double pointsPerGame, double targets) {
        return new WideReceiver(id, id, "TST", "", 3, 12, pointsPerGame * 12, pointsPerGame * 12,
                pointsPerGame * 12, targets * 0.65, 0, targets, 0, 6, 0, pointsPerGame * 3, 3, 5,
                targets, true);
    }

    private static void testTradeValueRewardsStars() {
        ScoringFormat format = ScoringFormat.HALF_PPR;
        Player star = receiver("star", 20, 130);
        Player starter = receiver("starter", 14, 90);
        Player waiver = receiver("waiver", 8, 50);
        require(Trade.tradeValue(waiver, format) == 0.0, "A waiver-level player should have no trade value.");
        require(Trade.tradeValue(star, format) > 2 * Trade.tradeValue(starter, format),
                "One star should be worth more than two average starters.");
        Player kicker = new Kicker("k", "Kicker", "TST", "", 4, 13,
                136.5, 136.5, 136.5, 0, 0, 0, 0, 0, 0, 31.5, 3, 0, 65, true);
        require(kicker.getRating(format) > starter.getRating(format)
                        && Trade.tradeValue(kicker, format) < Trade.tradeValue(starter, format),
                "A top kicker should be worth less in a trade than a starting receiver, "
                        + "because kickers are easy to replace.");
    }

    private static void testTradeVerdicts() {
        ScoringFormat format = ScoringFormat.HALF_PPR;
        Player star = receiver("star", 20, 130);
        Player starter = receiver("starter", 14, 90);
        Player twin = receiver("twin", 14, 90);
        Player flex = receiver("flex", 11, 70);
        require(new Trade(List.of(starter), List.of(twin), format).getVerdict().equals("FAIR TRADE"),
                "Equal players should make a fair trade.");
        Trade twoForOne = new Trade(List.of(star), List.of(starter, flex), format);
        require(twoForOne.getVerdict().equals("CLEAR LOSS"),
                "Giving a star for two lesser players should be a clear loss.");
        require(twoForOne.getValueChange() < 0, "Losing value should be negative.");
        require(twoForOne.getSummary().contains("drop someone"),
                "Getting more players than you give should mention roster space.");
        require(new Trade(List.of(starter, flex), List.of(star), format).getVerdict().equals("CLEAR WIN"),
                "Consolidating two lesser players into a star should be a clear win.");
        require(new Trade(List.of(star), List.of(), format).getVerdict().equals("INCOMPLETE"),
                "A trade with an empty side is incomplete.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
