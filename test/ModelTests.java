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
        testPositionRanks();
        testProjectionBlendsRecentForm();
        testLineupStartsBestHealthyPlayers();
        testMatchupsAndByes();
        testPlayoffSchedule();
        testStarsAreNeverBenchedForASlump();
        testWeeklyStartsAreSleepersAndGreatMatchups();
        testForgivingNameSearch();
        testEspnRowsBecomeSeasonAndWeeklyStats();
        testPlayerMatcherFindsSleeperIds();
        testStreamingArrayItems();
        testStatsSourceAndSnapshots();
        testEspnModeUsesEspnRanks();
        testLeaderboardRanksMatchEspn();
        testFantasyPositions();
        testLiveGameDayStats();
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
        for (String status : new String[] {"Out", "IR", "Doubtful", "Suspended"}) {
            Player hurt = new WideReceiver("hurt", "Hurt", "TST", status, 3, 8,
                    112, 112, 112, 40, 0, 70, 0, 4, 0, 42, 3, 15, 70, true);
            require(hurt.getVerdict(ScoringFormat.HALF_PPR).equals("OUT THIS WEEK"),
                    "A player listed as " + status + " should be OUT THIS WEEK, not told to start.");
        }
        Player questionable = new WideReceiver("q", "Q", "TST", "Questionable", 3, 8,
                112, 112, 112, 40, 0, 70, 0, 4, 0, 42, 3, 15, 70, true);
        require(!questionable.getVerdict(ScoringFormat.HALF_PPR).equals("OUT THIS WEEK"),
                "Questionable players can still play, so they keep a normal verdict.");
        Player activated = new WideReceiver("back", "Back", "TST", "", 3, 8,
                112, 112, 112, 40, 0, 70, 0, 4, 0, 42, 3, 15, 70, true);
        require(!activated.getVerdict(ScoringFormat.HALF_PPR).equals("OUT THIS WEEK"),
                "Once the injury report clears him, a player gets his normal verdict back.");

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
        require(String.join(" ", twoForOne.getReasons()).contains("drop 1 player"),
                "A two-for-one trade should explain that you'd have to drop someone.");
        require(twoForOne.getReasons().get(twoForOne.getReasons().size() - 1).startsWith("Bottom line"),
                "Every trade explanation should end with a bottom line.");
        require(String.join(" ", new Trade(List.of(starter), List.of(twin), format).getReasons()).contains("both sides are worth about the same"),
                "A fair trade should say both sides are worth about the same.");
        Trade withRoster = new Trade(List.of(flex), List.of(star), format, Matchups.empty(1), List.of(flex, starter));
        require(withRoster.getReasons().get(0).startsWith("Your best starting lineup goes from"),
                "With a roster, the explanation should start with how your lineup changes.");
        require(withRoster.getLineupAfter() > withRoster.getLineupBefore() && withRoster.getRosterFitScore() > 50,
                "Swapping a flex for a star should raise your lineup's projection.");
        require(String.join(" ", new Trade(List.of(star), List.of(starter), format).getReasons()).contains("My roster tab"),
                "Without a roster, the explanation should suggest adding one.");
        require(twoForOne.getScore() < 45 && new Trade(List.of(starter, flex), List.of(star), format).getScore() > 55,
                "Losing a star should score low; landing one should score high.");
        require(Math.abs(new Trade(List.of(starter), List.of(twin), format).getScore() - 50) <= 2,
                "Two equal players should score about 50, an even trade.");
        Player hurtStar = new WideReceiver("hurtstar", "Hurt Star", "TST", "Out", 3, 8,
                160, 160, 160, 60, 0, 120, 0, 8, 0, 42, 3, 15, 120, true);
        require(new Trade(List.of(starter), List.of(hurtStar), format).getHealthScore() < 50,
                "Getting an injured player should lower the health score.");
        require(twoForOne.getSummary().contains("drop someone"),
                "Getting more players than you give should mention roster space.");
        require(new Trade(List.of(starter, flex), List.of(star), format).getVerdict().equals("CLEAR WIN"),
                "Consolidating two lesser players into a star should be a clear win.");
        require(new Trade(List.of(star), List.of(), format).getVerdict().equals("INCOMPLETE"),
                "A trade with an empty side is incomplete.");
    }

    /** A player with a given season average and last-three-weeks average (half PPR). */
    private static Player formPlayer(String id, String position, String injury, double season, double recent) {
        double games = 10;
        double opportunity = position.equals("QB") ? 350 : position.equals("K") ? 50 : 80;
        if (position.equals("QB")) {
            return new Quarterback(id, id, "TST", injury, 4, games, season * games, season * games,
                    season * games, 0, 30, 0, 320, 15, 6, recent * 3, 3, 0, opportunity, true);
        }
        if (position.equals("RB")) {
            return new RunningBack(id, id, "TST", injury, 4, games, season * games, season * games,
                    season * games, 0, 70, 10, 0, 5, 1, recent * 3, 3, 0, opportunity, true);
        }
        if (position.equals("TE")) {
            return new TightEnd(id, id, "TST", injury, 4, games, season * games, season * games,
                    season * games, 0, 0, 60, 0, 4, 0, recent * 3, 3, 0, opportunity, true);
        }
        if (position.equals("K")) {
            return new Kicker(id, id, "TST", injury, 4, games, season * games, season * games,
                    season * games, 0, 0, 0, 0, 0, 0, recent * 3, 3, 0, opportunity, true);
        }
        return new WideReceiver(id, id, "TST", injury, 4, games, season * games, season * games,
                season * games, 0, 0, 80, 0, 5, 0, recent * 3, 3, 0, opportunity, true);
    }

    private static void testPositionRanks() {
        Player topWr = formPlayer("wr1", "WR", "", 18, 18);
        Player midWr = formPlayer("wr2", "WR", "", 12, 12);
        Player rb = formPlayer("rb1", "RB", "", 9, 9);
        Player unproven = new WideReceiver("wr0", "New", "TST", "", 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
        Map<ScoringFormat, Map<String, Integer>> ranks =
                PlayerDatabase.rankByPosition(List.of(midWr, rb, unproven, topWr));
        Map<String, Integer> fullPpr = ranks.get(ScoringFormat.PPR);
        require(fullPpr.get("wr1") == 1 && fullPpr.get("wr2") == 2, "Receivers should be ranked against receivers.");
        require(fullPpr.get("rb1") == 1, "The only running back should be RB1, whatever his rating.");
        require(!fullPpr.containsKey("wr0"), "Players with no games shouldn't be ranked.");
        require(StartSitAdvisor.rankLabel(topWr, fullPpr).equals("WR1"), "Rank labels look like WR1.");
    }

    private static void testProjectionBlendsRecentForm() {
        Player player = formPlayer("hot", "WR", "", 10, 16);
        require(Math.abs(StartSitAdvisor.baseProjection(player, ScoringFormat.HALF_PPR) - 11.8) < 1e-9,
                "Projection should be 70% season average (10) plus 30% recent form (16).");
        require(StartSitAdvisor.projectPoints(player, ScoringFormat.HALF_PPR, Matchups.empty(14)) == 11.8,
                "With no matchup data the projection isn't adjusted.");
        Player unproven = new WideReceiver("wr0", "New", "TST", "", 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
        require(StartSitAdvisor.baseProjection(unproven, ScoringFormat.HALF_PPR) == 0.0,
                "A player with no games projects for zero.");
    }

    private static void testLineupStartsBestHealthyPlayers() {
        ScoringFormat format = ScoringFormat.HALF_PPR;
        Player qb1 = formPlayer("qb1", "QB", "", 20, 21);
        Player qb2 = formPlayer("qb2", "QB", "", 15, 14);
        Player rbA = formPlayer("rbA", "RB", "", 15, 16);
        Player rbB = formPlayer("rbB", "RB", "", 11, 12);
        Player rbHurt = formPlayer("rbHurt", "RB", "Out", 19, 19);
        Player wrA = formPlayer("wrA", "WR", "", 16, 15);
        Player wrB = formPlayer("wrB", "WR", "", 13, 13);
        Player wrC = formPlayer("wrC", "WR", "", 10, 15);
        Player te = formPlayer("te1", "TE", "", 9, 8);
        Player kicker = formPlayer("k1", "K", "", 8, 9);
        List<StartSitCall> calls = StartSitAdvisor.buildLineup(
                List.of(qb2, rbHurt, wrC, rbB, te, qb1, wrA, kicker, wrB, rbA), format, Map.of(), Matchups.empty(14));
        require(calls.size() == StartSitAdvisor.LINEUP_SLOTS.length + 2,
                "Nine lineup slots plus two bench players.");
        require(calls.get(0).getPlayer() == qb1 && calls.get(0).getCall().equals("START"),
                "The better quarterback should start.");
        require(calls.get(0).getExplanation().startsWith("Start "), "Starters should get a start explanation.");
        // After both RB and WR spots are filled, wrC is the best RB/WR/TE left, so he takes FLEX.
        StartSitCall flex = calls.get(6);
        require(flex.getSlot().equals("FLEX") && flex.getPlayer() == wrC,
                "FLEX should go to the best remaining RB, WR, or TE.");
        require(calls.get(8).getSlot().equals("DEF") && calls.get(8).getCall().equals("EMPTY"),
                "With no defense on the roster, the DEF slot is empty.");
        boolean hurtBenched = false;
        boolean backupBenched = false;
        for (StartSitCall call : calls) {
            if (call.getPlayer() == rbHurt) {
                hurtBenched = call.getCall().equals("BENCH") && call.getExplanation().contains("listed as Out");
            }
            if (call.getPlayer() == qb2) {
                backupBenched = call.getCall().equals("BENCH") && call.getExplanation().contains("behind qb1");
            }
        }
        require(hurtBenched, "An injured player should be benched, and the reason should say so.");
        require(backupBenched, "The backup quarterback should be benched behind the starter.");
    }

    /** Six defenses; EZY gives up the most to receivers (40 a game), HRD the fewest (20). */
    private static Matchups sampleMatchups() {
        String[] defenses = {"EZY", "AAB", "AAC", "AAD", "AAE", "HRD"};
        double[] wrAllowed = {40, 35, 30, 30, 25, 20};
        Map<String, double[]> totals = new java.util.HashMap<>();
        Map<String, Integer> games = new java.util.HashMap<>();
        for (int i = 0; i < defenses.length; i++) {
            totals.put(defenses[i], new double[] {40, 50, wrAllowed[i] * 2, 20, 16, 14});
            games.put(defenses[i], 2);
        }
        Map<String, Matchups.Game> thisWeek = Map.of(
                "TST", new Matchups.Game("EZY", false, "2026-12-13", "pre_game"),
                "EZY", new Matchups.Game("TST", true, "2026-12-13", "pre_game"),
                "TUF", new Matchups.Game("HRD", true, "2026-12-14", "pre_game"),
                "HRD", new Matchups.Game("TUF", false, "2026-12-14", "pre_game"));
        return new Matchups(14, thisWeek, java.util.Set.of("TST", "EZY", "TUF", "HRD", "BYE"), totals, games);
    }

    private static void testPlayoffSchedule() {
        require(java.util.Arrays.equals(PlayoffSchedule.playoffWeeks(12), new int[] {15, 16, 17})
                        && java.util.Arrays.equals(PlayoffSchedule.playoffWeeks(16), new int[] {16, 17})
                        && java.util.Arrays.equals(PlayoffSchedule.playoffWeeks(18), new int[] {18}),
                "The playoff weeks should be what's left of Weeks 15-17 (or Week 18 after that).");
        // Week 15: TST plays EZY (great); Week 16: TST plays HRD (very tough); Week 17: TST is on bye.
        String[] defenses = {"EZY", "AAB", "AAC", "AAD", "AAE", "HRD"};
        double[] wrAllowed = {40, 35, 30, 30, 25, 20};
        Map<String, double[]> totals = new java.util.HashMap<>();
        Map<String, Integer> games = new java.util.HashMap<>();
        for (int i = 0; i < defenses.length; i++) {
            totals.put(defenses[i], new double[] {40, 50, wrAllowed[i] * 2, 20, 16, 14});
            games.put(defenses[i], 2);
        }
        Map<String, Matchups.Game> week15 = Map.of(
                "TST", new Matchups.Game("EZY", false, "2026-12-20", "pre_game"),
                "EZY", new Matchups.Game("TST", true, "2026-12-20", "pre_game"));
        Map<Integer, Map<String, Matchups.Game>> later = Map.of(
                16, Map.of("TST", new Matchups.Game("HRD", true, "2026-12-27", "pre_game"),
                        "HRD", new Matchups.Game("TST", false, "2026-12-27", "pre_game")),
                17, Map.of("EZY", new Matchups.Game("HRD", true, "2027-01-03", "pre_game"),
                        "HRD", new Matchups.Game("EZY", false, "2027-01-03", "pre_game")));
        Matchups matchups = new Matchups(15, week15, java.util.Set.of("TST", "EZY", "HRD"), totals, games, later);
        Player receiver = formPlayer("wr", "WR", "", 12, 12);
        PlayoffSchedule schedule = new PlayoffSchedule(List.of(receiver), ScoringFormat.HALF_PPR, matchups);
        require(schedule.getCell(0, 0).getOpponent().equals("EZY") && schedule.getCell(0, 0).getGrade().equals("great")
                        && schedule.getCell(0, 0).getProjected() == 15.0,
                "Week 15 vs the softest defense should be a great matchup with a +25% projection.");
        require(schedule.getCell(0, 1).getGrade().equals("very tough") && schedule.getCell(0, 1).isHome(),
                "Week 16 vs the toughest defense should be very tough.");
        require(schedule.getCell(0, 2).isBye() && schedule.getCell(0, 2).getProjected() == 0.0,
                "A team missing from a later week's games is on bye that week.");
        require(String.join(" ", schedule.getNotes()).contains("on bye in Week 17"),
                "The notes should warn about a playoff bye.");
        require(schedule.getLineupProjection(0) == 15.0, "The lineup projection should use that week's matchups.");
    }

    private static void testMatchupsAndByes() {
        Matchups matchups = sampleMatchups();
        ScoringFormat format = ScoringFormat.HALF_PPR;
        Player receiver = formPlayer("wr", "WR", "", 12, 12);
        require(Math.abs(matchups.getLeagueAverage("WR") - 30.0) < 1e-9, "League average should be the column average.");
        require(matchups.getAllowedRank("EZY", "WR") == 1 && matchups.getGrade("EZY", "WR").equals("great"),
                "The defense that allows the most to receivers is a great matchup.");
        require(matchups.getMatchupFactor(receiver) == 1.25,
                "A 40-vs-30 matchup is +33%, which is capped at +25%.");
        require(StartSitAdvisor.projectPoints(receiver, format, matchups) == 15.0,
                "A 12-point projection should become 15 with a +25% matchup.");
        Player onBye = new WideReceiver("bye", "Bye Guy", "BYE", "", 4, 10, 150, 150, 150, 0, 0, 80, 0, 5, 0,
                45, 3, 0, 80, true);
        require(matchups.isOnBye("BYE") && !StartSitAdvisor.canPlay(onBye, matchups),
                "A team missing from this week's games is on bye.");
        require(StartSitAdvisor.projectPoints(onBye, format, matchups) == 0.0, "A player on bye projects for zero.");
        StartSitCall advice = StartSitAdvisor.advise(onBye, format, Map.of("bye", 1), Map.of(), matchups);
        require(advice.getCall().equals("SIT") && advice.getExplanation().contains("on bye"),
                "Even a WR1 should sit when his team is on bye.");
        require(StartSitAdvisor.advise(receiver, format, Map.of(), Map.of("wr", 5), matchups)
                        .getExplanation().contains("EZY allows 40.0 fantasy points per game to WRs"),
                "The advice should explain the matchup.");
        require(!Matchups.empty(14).isOnBye("TST"), "Without a schedule nobody is marked as on bye.");
    }

    private static void testStarsAreNeverBenchedForASlump() {
        Matchups matchups = sampleMatchups();
        ScoringFormat format = ScoringFormat.HALF_PPR;
        // A WR3 on the season (20 a game) who's averaged 12 lately, facing the toughest defense.
        Player star = new WideReceiver("star", "Star Receiver", "TUF", "", 5, 10, 200, 200, 200, 0, 0, 100,
                0, 8, 0, 36, 3, 0, 100, true);
        Map<String, Integer> seasonRanks = Map.of("star", 3);
        Map<String, Integer> weekRanks = Map.of("star", 35);
        String call = StartSitAdvisor.verdict(star, seasonRanks, weekRanks, matchups);
        require(call.equals("START"), "A top-15 receiver shouldn't be told to sit because of a slump, got " + call);
        String text = StartSitAdvisor.advise(star, format, seasonRanks, weekRanks, matchups).getExplanation();
        require(text.contains("short slump") && text.contains("tough"),
                "The explanation should say the slump doesn't outweigh the season and mention the tough matchup.");
        Player hurt = new WideReceiver("hurt", "Hurt Star", "TUF", "Out", 5, 10, 200, 200, 200, 0, 0, 100,
                0, 8, 0, 60, 3, 0, 100, true);
        require(StartSitAdvisor.verdict(hurt, Map.of("hurt", 1), Map.of(), matchups).equals("SIT"),
                "A star who's ruled out should still sit.");
    }

    private static void testWeeklyStartsAreSleepersAndGreatMatchups() {
        Matchups matchups = sampleMatchups();
        ScoringFormat format = ScoringFormat.HALF_PPR;
        Player sleeper = formPlayer("sleeper", "WR", "", 9, 14);
        Player starterEasy = formPlayer("starter", "WR", "", 16, 16);
        Player nobody = formPlayer("nobody", "WR", "", 5, 5);
        Map<String, Integer> seasonRanks = Map.of("sleeper", 40, "starter", 6, "nobody", 80);
        Map<String, Integer> weekRanks = Map.of("sleeper", 20, "starter", 4, "nobody", 70);
        List<StartSitCall> starts = StartSitAdvisor.weeklyStarts(
                List.of(nobody, starterEasy, sleeper), format, seasonRanks, weekRanks, matchups, 10);
        require(starts.size() == 2, "Only the sleeper and the starter with a great matchup should be listed.");
        require(starts.get(0).getPlayer() == sleeper && starts.get(0).getCall().equals("SLEEPER"),
                "Sleepers come first.");
        require(starts.get(1).getPlayer() == starterEasy && starts.get(1).getCall().equals("GREAT MATCHUP"),
                "A starter facing the most generous defense is a great-matchup start.");
        for (StartSitCall call : starts) {
            require(!call.getCall().equals("SIT"), "The weekly list only has starts.");
        }
    }

    private static void testForgivingNameSearch() {
        require(NameSearch.score("Jaxon Smith-Njigba", "SEA", "jsn") == 3, "Initials should find JSN.");
        require(NameSearch.score("Ja'Marr Chase", "CIN", "jamarr chase") == 4, "Punctuation shouldn't matter.");
        require(NameSearch.score("Ja'Marr Chase", "CIN", "jammar chase") == 1, "A small typo should still match.");
        require(NameSearch.score("Joe Burrow", "CIN", "burrow") == 4, "A last name should match.");
        require(NameSearch.score("Joe Burrow", "CIN", "cin") == 4, "A team abbreviation should match.");
        require(NameSearch.score("Joe Burrow", "CIN", "zzzz") == 0, "Unrelated text shouldn't match.");
        require(NameSearch.editDistance("jammar", "jamarr") == 2, "Edit distance counts letter changes.");
    }

    private static void testEspnRowsBecomeSeasonAndWeeklyStats() {
        String receiver = "{\"id\":4241478,\"ratings\":{\"0\":{\"positionalRanking\":8,\"totalRanking\":30,"
                + "\"totalRating\":31.5}},\"player\":{\"id\":4241478,\"fullName\":\"Test Receiver\","
                + "\"defaultPositionId\":3,\"proTeamId\":8,\"rankings\":{\"3\":[{\"rank\":0,\"averageRank\":21.0,"
                + "\"rankType\":\"STANDARD\",\"slotId\":4},{\"rank\":5,\"rankType\":\"PPR\",\"slotId\":4}],"
                + "\"4\":[{\"rank\":0,\"averageRank\":9.5,\"rankType\":\"PPR\",\"slotId\":4},"
                + "{\"rank\":0,\"averageRank\":11.25,\"rankType\":\"STANDARD\",\"slotId\":4}]},\"stats\":["
                + "{\"seasonId\":2026,\"scoringPeriodId\":1,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":20.5,\"stats\":{\"53\":6,\"58\":9,\"43\":1}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":2,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":0,\"stats\":{}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":3,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":11.0,\"stats\":{\"53\":4,\"58\":7}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":3,\"statSourceId\":1,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":15.0,\"stats\":{\"53\":5}},"
                + "{\"seasonId\":2025,\"scoringPeriodId\":3,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":30.0,\"stats\":{\"53\":9}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":4,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":9.0,\"stats\":{\"53\":3,\"58\":4}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":0,\"statSourceId\":0,\"statSplitTypeId\":0,"
                + "\"appliedTotal\":40.5,\"stats\":{\"53\":13,\"58\":20,\"43\":1}}]}}";
        String defense = "{\"id\":-16008,\"player\":{\"id\":-16008,\"fullName\":\"Lions D/ST\","
                + "\"defaultPositionId\":16,\"proTeamId\":8,\"stats\":[{\"seasonId\":2026,\"scoringPeriodId\":1,"
                + "\"statSourceId\":0,\"statSplitTypeId\":1,\"appliedTotal\":12,\"stats\":{\"99\":4,\"95\":2}}]}}";
        String stranger = "{\"id\":99,\"player\":{\"id\":99,\"fullName\":\"Nobody Known\","
                + "\"defaultPositionId\":2,\"proTeamId\":8,\"stats\":[]}}";
        PlayerMatcher matcher = new PlayerMatcher();
        matcher.add("sleeper-wr", "4241478", "Test Receiver", "WR", "DET");
        matcher.add("DET", "", "Detroit Lions", "DEF", "DET");
        EspnFeed.Result result = new EspnFeed.Result();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String element : List.of(receiver, defense, stranger, receiver)) {
            EspnFeed.addPlayer(JsonParser.parse(element), "2026", 3, matcher, seen, result);
        }
        require(result.getEspnPlayers() == 3 && result.getMatched() == 2 && result.getUnmatched() == 1,
                "Two ESPN players should match, one shouldn't, and repeats are ignored.");
        Map<String, Object> season = result.seasonStats.get("sleeper-wr");
        require((Double) season.get("gms_active") == 3.0,
                "This season's real games count, including one already played this week (week 4), "
                + "and an empty week means he didn't play.");
        require((Double) season.get("pts_ppr") == 40.5 && (Double) season.get("rec") == 13.0,
                "Season totals come from ESPN's own season row (PPR); projections and last season are left out.");
        require((Double) season.get("pts_std") == 27.5 && (Double) season.get("pts_half_ppr") == 34.0,
                "Standard and half PPR come from taking receptions back out.");
        require((Double) season.get("rec_tgt") == 20.0 && (Double) season.get("rec_td") == 1.0,
                "ESPN stat IDs become the app's stat names.");
        WeeklyLog log = result.weeklyLogs.get("sleeper-wr");
        require(log.getWeeks() == 4 && log.getGamesPlayed() == 3 && !log.playedWeek(2)
                && log.getPoints(1, ScoringFormat.STANDARD) == 14.5 && log.playedWeek(4),
                "The weekly log covers this week too, skips the empty week, and stores each format.");
        require((Double) result.recentStats.get("sleeper-wr").get("games") == 2.0,
                "Recent form should count the last three completed weeks.");
        double[] experts = result.expertRanks.get("sleeper-wr");
        require(experts[0] == 9.5 && experts[1] == 11.25,
                "This week's expert ranks come from the next week's consensus averageRank (PPR and standard).");
        Map<String, Object> defenseStats = result.seasonStats.get("DET");
        require((Double) defenseStats.get("sack") == 4.0 && (Double) defenseStats.get("pts_ppr") == 12.0,
                "A D/ST should match the Sleeper defense for its team.");
    }

    private static void testPlayerMatcherFindsSleeperIds() {
        PlayerMatcher matcher = new PlayerMatcher();
        matcher.add("100", "555", "Ja'Marr Chase", "WR", "CIN");
        matcher.add("200", "", "Marvin Harrison Jr.", "WR", "ARI");
        matcher.add("300", "", "Josh Allen", "QB", "BUF");
        matcher.add("301", "", "Josh Allen", "QB", "JAX");
        matcher.add("BUF", "", "Buffalo Bills", "DEF", "BUF");
        require("100".equals(matcher.match("555", "Somebody Else", "WR", "CIN")), "ESPN ID wins when Sleeper has it.");
        require("100".equals(matcher.match("1", "JaMarr Chase", "WR", "CIN")), "Punctuation shouldn't matter.");
        require("200".equals(matcher.match("2", "Marvin Harrison", "WR", "ARI")), "Jr. shouldn't matter.");
        require("300".equals(matcher.match("3", "Josh Allen", "QB", "BUF")), "The team breaks a name tie.");
        require(matcher.match("4", "Josh Allen", "QB", "MIA") == null, "An unbreakable tie isn't guessed.");
        require(matcher.match("5", "Josh Allen", "RB", "BUF") == null, "The position has to match too.");
        require("BUF".equals(matcher.match("-16002", "Bills D/ST", "DEF", "BUF")), "Defenses match by team.");

        // Sleeper swapped two players' ESPN IDs: the real names should win.
        matcher.add("5094", "3915486", "Ryan Izzo", "TE", "SEA");
        matcher.add("5133", "3122920", "Tyler Conklin", "TE", "DET");
        require("5133".equals(matcher.match("3915486", "Tyler Conklin", "TE", "DET"))
                && "5094".equals(matcher.match("3122920", "Ryan Izzo", "TE", "SEA")),
                "A wrong stored ESPN ID loses to a clear match on the name.");
        // A nickname with the ID stored still matches by ID.
        matcher.add("5848", "4241372", "Marquise Brown", "WR", "FA");
        require("5848".equals(matcher.match("4241372", "Hollywood Brown", "WR", "FA")), "The ID covers nicknames.");
        // A nickname with no stored ID: same last name, position, and team.
        matcher.add("8122", "", "Zonovan Knight", "RB", "ARI");
        require("8122".equals(matcher.match("4427728", "Bam Knight", "RB", "ARI")),
                "A nickname matches when only one player shares the last name, position, and team.");
        matcher.add("900", "", "Al Smith", "WR", "NYJ");
        matcher.add("901", "", "Bo Smith", "WR", "NYJ");
        require(matcher.match("77", "Cy Smith", "WR", "NYJ") == null, "Two possible nicknames means no guess.");
        // An inactive old record doesn't block the active player.
        matcher.add("old", "", "Same Name", "WR", "FA", false);
        matcher.add("new", "", "Same Name", "WR", "NYJ", true);
        require("new".equals(matcher.match("88", "Same Name", "WR", "DAL")), "Active players come first.");
    }

    private static void testFantasyPositions() {
        require("RB".equals(PlayerDatabase.fantasyPosition(Map.of("position", "FB", "fantasy_positions", List.of("RB")))),
                "A fullback counts as an RB.");
        require("WR".equals(PlayerDatabase.fantasyPosition(Map.of("position", "DB", "fantasy_positions", List.of("DB", "WR")))),
                "A two-way player uses his first fantasy position.");
        require("QB".equals(PlayerDatabase.fantasyPosition(Map.of("position", "QB"))), "Normal positions stay.");
        require("OL".equals(PlayerDatabase.fantasyPosition(Map.of("position", "OL", "fantasy_positions", List.of("OL")))),
                "Non-fantasy positions stay non-fantasy.");
    }

    private static void testStreamingArrayItems() {
        List<Object> items = new java.util.ArrayList<>();
        JsonParser.forEachArrayItem("{\"meta\":{\"a\":[1,2]},\"players\":[{\"x\":1},{\"x\":2}],\"z\":3}",
                "players", items::add);
        require(items.size() == 2, "Each player should be handed over once, and other fields skipped.");
    }

    private static void testStatsSourceAndSnapshots() {
        require(StatsSource.from("ESPN") == StatsSource.ESPN && StatsSource.from("espn") == StatsSource.ESPN,
                "espn in any case means ESPN.");
        require(StatsSource.from(null) == StatsSource.SLEEPER && StatsSource.from("yahoo") == StatsSource.SLEEPER,
                "Anything else means Sleeper.");
        Player top = formPlayer("top", "WR", "", 18, 18);
        Player next = formPlayer("next", "WR", "", 12, 12);
        PlayerSnapshot snapshot = new PlayerSnapshot(StatsSource.ESPN, List.of(next, top), List.of(), false);
        require(top.getPositionRank(ScoringFormat.PPR) == 1 && next.getPositionRank(ScoringFormat.PPR) == 2,
                "A snapshot should give each player his own position rank.");
        require(snapshot.findPlayer("next") == next && snapshot.getSource() == StatsSource.ESPN,
                "A snapshot should find its own players.");
        PlayerDatabase database = new PlayerDatabase();
        require(database.snapshot(StatsSource.ESPN).getSource() == StatsSource.SLEEPER,
                "Until ESPN loads, asking for ESPN falls back to Sleeper.");
    }

    private static void testEspnModeUsesEspnRanks() {
        Player high = formPlayer("high", "WR", "", 18, 18);
        Player mid = formPlayer("mid", "WR", "", 16, 16);
        Player low = formPlayer("low", "WR", "", 12, 12);
        Player unplayed = new WideReceiver("none", "No Stats", "TST", "", 1, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false);
        // ESPN's ranks are used as given, even when the app's own rating would order them differently.
        Map<ScoringFormat, Map<String, Integer>> espnRanks = new java.util.EnumMap<>(ScoringFormat.class);
        for (ScoringFormat format : ScoringFormat.values()) {
            espnRanks.put(format, Map.of("high", 3, "mid", 2));
        }
        espnRanks.put(ScoringFormat.STANDARD, Map.of("high", 1, "mid", 4, "low", 2));
        Map<String, double[]> experts = Map.of("low", new double[] {4.5, 0.0}, "high", new double[] {7.0, 2.0});
        new PlayerSnapshot(StatsSource.ESPN, List.of(low, unplayed, mid, high), List.of(), false, espnRanks, experts);
        require(mid.getPositionRank(ScoringFormat.PPR) == 2 && high.getPositionRank(ScoringFormat.PPR) == 3,
                "ESPN mode shows ESPN's own position ranks.");
        require(high.getPositionRank(ScoringFormat.STANDARD) == 1 && mid.getPositionRank(ScoringFormat.STANDARD) == 4
                && low.getPositionRank(ScoringFormat.STANDARD) == 2, "Each scoring format has its own ESPN ranks.");
        require(low.getPositionRank(ScoringFormat.PPR) == 0 && unplayed.getPositionRank(ScoringFormat.PPR) == 0,
                "A player ESPN doesn't rank shows as unranked.");
        require(low.getExpertRank(ScoringFormat.PPR) == 1 && high.getExpertRank(ScoringFormat.PPR) == 2,
                "This week's expert ranks follow the experts' average rank.");
        require(high.getExpertRank(ScoringFormat.STANDARD) == 1 && low.getExpertRank(ScoringFormat.STANDARD) == 0,
                "Standard uses ESPN's standard expert rankings.");
        String advice = StartSitAdvisor.advise(high, ScoringFormat.PPR, Map.of("high", 3), Map.of("high", 3),
                Matchups.empty(14)).getExplanation();
        require(advice.contains("ESPN's experts rank him WR2 for this week"), "Advice should mention ESPN's expert rank.");
    }

    private static void testLeaderboardRanksMatchEspn() {
        EspnFeed.Result result = new EspnFeed.Result();
        result.sleeperIds.put("1", "alpha");
        result.sleeperIds.put("2", "bravo");
        result.sleeperIds.put("3", "charlie");
        result.sleeperIds.put("5", "echo");
        result.sleeperIds.put("6", "fox");
        // {standard, half PPR, full PPR} season points and % rostered.
        List<EspnFeed.LeaderEntry> rbBoard = List.of(
                new EspnFeed.LeaderEntry("1", "RB", new double[] {150.0, 160.0, 170.0}, 99.0),
                new EspnFeed.LeaderEntry("2", "RB", new double[] {120.0, 150.0, 180.0}, 98.0),
                new EspnFeed.LeaderEntry("3", "RB", new double[] {140.0, 155.0, 170.0}, 99.5),
                new EspnFeed.LeaderEntry("4", "RB", new double[] {200.0, 200.0, 200.0}, 50.0),   // not in Sleeper
                new EspnFeed.LeaderEntry("5", "RB", new double[] {-1.0, -1.0, -1.0}, 1.0),
                new EspnFeed.LeaderEntry("6", "RB", new double[] {0.0, 0.0, 0.0}, 60.0),
                new EspnFeed.LeaderEntry("7", "WR", new double[] {175.0, 175.0, 175.0}, 70.0)); // WR eligible at RB
        EspnFeed.rankLikeLeaders(Map.of(2, rbBoard), result);
        Map<String, Integer> ppr = result.positionRanks.get(ScoringFormat.PPR);
        // Full PPR order: 4 (200), bravo (180), 7 (175), charlie (170, 99.5% rostered), alpha (170, 99%), echo (-1).
        require(ppr.get("bravo") == 2 && ppr.get("charlie") == 4 && ppr.get("alpha") == 5,
                "Ranks follow season points, ties go to the more-rostered player, and players ESPN lists "
                + "that the app doesn't know still take their spot.");
        require(ppr.get("echo") == 6 && !ppr.containsKey("fox"),
                "Negative points still rank (last); zero points isn't ranked.");
        require(result.positionRanks.get(ScoringFormat.FULL_PPR).equals(ppr), "Full PPR and PPR are the same.");
        Map<String, Integer> standard = result.positionRanks.get(ScoringFormat.STANDARD);
        require(standard.get("alpha") == 3 && standard.get("charlie") == 4 && standard.get("bravo") == 5,
                "Standard has its own order (200, 175, alpha 150, charlie 140, bravo 120).");
        Map<String, Integer> half = result.positionRanks.get(ScoringFormat.HALF_PPR);
        require(half.get("alpha") == 3 && half.get("charlie") == 4 && half.get("bravo") == 5,
                "Half PPR has its own order too (200, 175, alpha 160, charlie 155, bravo 150).");
    }

    private static Player livePlayer(String id, String name, String team, String position) {
        if (position.equals("QB")) {
            return new Quarterback(id, name, team, "", 4, 10, 200, 200, 200, 0, 30, 0, 320, 15, 6, 60, 3, 0, 350, true);
        }
        if (position.equals("K")) {
            return new Kicker(id, name, team, "", 4, 10, 90, 90, 90, 0, 0, 0, 0, 0, 0, 27, 3, 0, 50, true);
        }
        if (position.equals("DEF")) {
            return new Defense(id, name, team, "", 99, 10, 80, 80, 80, 0, 0, 0, 0, 3, 0, 24, 3, 0, 60, true);
        }
        return new WideReceiver(id, name, team, "", 4, 10, 100, 130, 160, 60, 0, 90, 0, 6, 1, 45, 3, 18, 90, true);
    }

    private static final String SCOREBOARD = "{\"week\":{\"number\":14},\"events\":["
            + "{\"date\":\"2026-12-15T01:15Z\",\"competitions\":[{\"status\":{\"type\":{\"state\":\"in\","
            + "\"shortDetail\":\"11:40 - 4th\"}},\"competitors\":["
            + "{\"homeAway\":\"home\",\"score\":\"20\",\"team\":{\"abbreviation\":\"JAX\"}},"
            + "{\"homeAway\":\"away\",\"score\":\"9\",\"team\":{\"abbreviation\":\"PIT\"}}]}]},"
            + "{\"date\":\"2026-12-14T18:00Z\",\"competitions\":[{\"status\":{\"type\":{\"state\":\"post\","
            + "\"shortDetail\":\"Final/OT\"}},\"competitors\":["
            + "{\"homeAway\":\"home\",\"score\":\"19\",\"team\":{\"abbreviation\":\"WSH\"}},"
            + "{\"homeAway\":\"away\",\"score\":\"22\",\"team\":{\"abbreviation\":\"HOU\"}}]}]},"
            + "{\"date\":\"2026-12-21T18:00Z\",\"competitions\":[{\"status\":{\"type\":{\"state\":\"pre\","
            + "\"shortDetail\":\"12/21 - 1:00 PM EST\"}},\"competitors\":["
            + "{\"homeAway\":\"home\",\"score\":\"0\",\"team\":{\"abbreviation\":\"KC\"}},"
            + "{\"homeAway\":\"away\",\"score\":\"0\",\"team\":{\"abbreviation\":\"DEN\"}}]}]}]}";

    private static String espnWeekPlayer(long id, double points, String stats, double projected, double projectedCatches) {
        return "{\"id\":" + id + ",\"player\":{\"id\":" + id + ",\"stats\":["
                + "{\"seasonId\":2026,\"scoringPeriodId\":14,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":" + points + ",\"stats\":" + stats + "},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":14,\"statSourceId\":1,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":" + projected + ",\"stats\":{\"53\":" + projectedCatches + "}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":13,\"statSourceId\":0,\"statSplitTypeId\":1,"
                + "\"appliedTotal\":99,\"stats\":{\"53\":20}},"
                + "{\"seasonId\":2026,\"scoringPeriodId\":0,\"statSourceId\":0,\"statSplitTypeId\":0,"
                + "\"appliedTotal\":300,\"stats\":{\"53\":70}}]}}";
    }

    private static void testLiveGameDayStats() {
        Map<String, LiveGame> games = LiveFeed.parseScoreboard(SCOREBOARD);
        LiveGame jaguars = games.get("JAX");
        require(jaguars.getState() == GameState.LIVE && jaguars.isHome() && jaguars.getTeamScore() == 20
                && jaguars.getOpponentScore() == 9 && jaguars.getDetail().equals("11:40 - 4th")
                && jaguars.getScoreLine().equals("JAX 20, PIT 9") && jaguars.getMatchupLabel().equals("vs PIT"),
                "The scoreboard gives each team its opponent, score, and clock.");
        require(games.get("PIT").getMatchupLabel().equals("@ JAX") && games.get("PIT").getTeamScore() == 9,
                "The other team sees the same game from its side.");
        require(games.get("WAS").getState() == GameState.FINAL && !games.containsKey("WSH"),
                "ESPN's WSH becomes the app's WAS, and finished games are FINAL.");
        require(games.get("KC").getState() == GameState.PREGAME && games.get("KC").getScoreLine().isEmpty()
                && games.get("KC").getKickoff().equals("2026-12-21T18:00Z"),
                "A game that hasn't started has a kickoff time and no score yet.");
        require(LiveFeed.gameFor("SEA", games).getState() == GameState.BYE, "A team not on the scoreboard is on bye.");
        require(LiveFeed.gameFor("FA", games).getState() == GameState.NO_GAME, "A free agent has no game.");

        Player receiver = livePlayer("wr", "Live Receiver", "JAX", "WR");
        Player quarterback = livePlayer("qb", "Live Passer", "PIT", "QB");
        Player kicker = livePlayer("k", "Live Kicker", "WAS", "K");
        Player defense = livePlayer("HOU", "Houston Texans", "HOU", "DEF");
        Player resting = livePlayer("bye", "Bye Guy", "SEA", "WR");
        Player unknown = livePlayer("none", "No Espn", "KC", "WR");
        String fantasy = "{\"players\":["
                + espnWeekPlayer(1, 16.3, "{\"53\":8,\"58\":11,\"42\":83,\"23\":0,\"24\":0}", 12.5, 5) + ","
                + espnWeekPlayer(2, 14.48, "{\"0\":27,\"1\":18,\"3\":212,\"4\":2,\"20\":1,\"23\":4,\"24\":21,\"72\":1}", 15, 0) + ","
                + espnWeekPlayer(3, 11, "{\"83\":3,\"84\":4,\"86\":2,\"87\":2}", 8, 0) + ","
                + espnWeekPlayer(-16034, 9, "{\"120\":19,\"99\":3,\"95\":1}", 7, 0) + ","
                + espnWeekPlayer(5, 0, "{}", 10, 4) + "]}";
        int[] fetches = new int[2];
        String[] fail = {""};
        long[] now = {1_000_000L};
        LiveFeed.Fetcher fetcher = (url, headers) -> {
            if (!fail[0].isEmpty()) {
                throw new IllegalStateException(fail[0]);
            }
            if (url.startsWith("scoreboard")) {
                require(url.equals("scoreboard"), "The plain scoreboard already shows this week, so no week is asked for.");
                fetches[0]++;
                return SCOREBOARD;
            }
            require(url.contains("scoringPeriodId=14") && headers.get("X-Fantasy-Filter").contains("filterIds")
                    && !headers.get("X-Fantasy-Filter").contains("limit"),
                    "ESPN is asked only for the players being looked up (with no limit, which ESPN refuses without a sort).");
            fetches[1]++;
            return fantasy;
        };
        LiveFeed feed = new LiveFeed(fetcher, () -> now[0], "espn", "scoreboard");
        Map<String, String> espnIds = Map.of("wr", "1", "qb", "2", "k", "3", "HOU", "-16034", "bye", "5");
        List<Player> watched = List.of(receiver, quarterback, kicker, defense, resting, unknown);
        LiveFeed.Report report = feed.lookUp(watched, espnIds, "2026", 14);
        List<LiveLine> lines = report.getLines();
        LiveLine wr = lines.get(0);
        require(wr.getPoints(ScoringFormat.PPR) == 16.3 && Math.abs(wr.getPoints(ScoringFormat.HALF_PPR) - 12.3) < 1e-9
                && Math.abs(wr.getPoints(ScoringFormat.STANDARD) - 8.3) < 1e-9,
                "Live points are ESPN's PPR total, with catches taken back out for half PPR and standard.");
        require(wr.getProjected(ScoringFormat.PPR) == 12.5 && wr.getProjected(ScoringFormat.STANDARD) == 7.5,
                "ESPN's projection for this week is there too.");
        require(wr.getStatLine().equals(List.of("8 catches (11 tgt), 83 yds")),
                "A receiver's stat line shows catches, targets, and yards; zero rushing is left out.");
        require(wr.getGame().getState() == GameState.LIVE && wr.getStatus().isEmpty(), "He's in a live game.");
        require(lines.get(1).getStatLine().equals(List.of("18/27, 212 pass yds", "2 pass TD", "1 INT",
                "4 carries, 21 rush yds", "1 fumble lost")), "A quarterback's line has passing, then rushing.");
        require(lines.get(2).getStatLine().equals(List.of("3/4 FG", "2/2 XP"))
                && lines.get(2).getGame().getState() == GameState.FINAL, "A kicker's line has field goals and extra points.");
        require(lines.get(3).getStatLine().equals(List.of("19 pts allowed", "3 sacks", "1 INT")),
                "A defense's line has points allowed, sacks, and takeaways.");
        require(lines.get(4).getGame().getState() == GameState.BYE && lines.get(4).getStatus().equals("On bye this week.")
                && !lines.get(4).hasStats(), "A player on bye says so.");
        require(!lines.get(5).isListedByEspn() && lines.get(5).getStatus().startsWith("ESPN has no live stats"),
                "A player with no ESPN ID has no live stats.");
        require(report.getNote().isEmpty() && fetches[0] == 1 && fetches[1] == 1,
                "One scoreboard request and one stats request cover everyone.");

        now[0] += 10_000;
        feed.lookUp(watched, espnIds, "2026", 14);
        require(fetches[0] == 1 && fetches[1] == 1, "Within 30 seconds, answers come from memory, not ESPN.");
        now[0] += 25_000;
        feed.lookUp(watched, espnIds, "2026", 14);
        require(fetches[0] == 2 && fetches[1] == 2, "After 30 seconds, ESPN is asked again.");
        now[0] += 31_000;
        fail[0] = "ESPN is down";
        LiveFeed.Report stale = feed.lookUp(watched, espnIds, "2026", 14);
        require(stale.getLines().get(0).getPoints(ScoringFormat.PPR) == 16.3 && !stale.getNote().isEmpty()
                && stale.getUpdatedAt() == 1_035_000L,
                "If ESPN stops answering, the last numbers stay up with a note saying how old they are.");

        // When ESPN's plain scoreboard has moved on to another week, the app's week is asked for by number.
        List<String> asked = new java.util.ArrayList<>();
        LiveFeed lagging = new LiveFeed((url, headers) -> {
            asked.add(url);
            if (url.equals("scoreboard")) {
                return SCOREBOARD.replace("\"number\":14", "\"number\":15");
            }
            return url.startsWith("scoreboard?") ? SCOREBOARD : "{\"players\":[]}";
        }, () -> 0L, "espn", "scoreboard");
        LiveFeed.Report laggingReport = lagging.lookUp(List.of(receiver), Map.of("wr", "1"), "2026", 14);
        require(asked.contains("scoreboard?seasontype=2&week=14&dates=2026")
                && laggingReport.getLines().get(0).getGame().getState() == GameState.LIVE,
                "A scoreboard for a different week makes the app ask for its own week.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
