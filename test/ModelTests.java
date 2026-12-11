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

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
