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

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
