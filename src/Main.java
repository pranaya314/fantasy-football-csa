import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

public class Main {
    private static PlayerDatabase database;
    /** Full PPR unless the request asks for another format. */
    private static final String DEFAULT_FORMAT = "PPR";
    private static final LiveFeed LIVE = LiveFeed.fromEnvironment();

    public static void main(String[] args) throws IOException {
        database = new PlayerDatabase();
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.createContext("/", Main::handleRequest);
        server.setExecutor(Executors.newFixedThreadPool(8));
        ScheduledExecutorService refreshExecutor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "nfl-player-refresh");
            thread.setDaemon(true);
            return thread;
        });
        server.start();
        System.out.println("Fantasy Football Rookie Rater listening on port " + port);
        System.out.println(database.getDataNote() + " Players loaded: " + database.size());
        Thread initialRefresh = new Thread(Main::refreshSafely, "nfl-player-initial-refresh");
        initialRefresh.setDaemon(true);
        initialRefresh.start();
        refreshExecutor.scheduleWithFixedDelay(Main::refreshSafely, 30, 30, TimeUnit.MINUTES);
    }

    private static void handleRequest(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/") || path.equals("/index.html")) {
                servePage(exchange, "index.html");
            } else if (path.equals("/privacy") || path.equals("/privacy.html")) {
                servePage(exchange, "privacy.html");
            } else if (path.equals("/api/health")) {
                sendJson(exchange, 200, "{\"status\":\"ok\",\"players\":"
                        + database.size() + ",\"season\":\"" + escape(database.getSeason())
                        + "\",\"week\":" + database.getCurrentWeek() + "}");
            } else if (path.equals("/api/players")) {
                servePlayers(exchange);
            } else if (path.startsWith("/api/players/")) {
                servePlayer(exchange, path.substring("/api/players/".length()));
            } else if (path.equals("/api/compare")) {
                serveComparison(exchange);
            } else if (path.equals("/api/waivers")) {
                serveWaivers(exchange);
            } else if (path.equals("/api/trade")) {
                serveTrade(exchange);
            } else if (path.equals("/api/schedule")) {
                serveSchedule(exchange);
            } else if (path.equals("/api/lineup")) {
                serveLineup(exchange);
            } else if (path.equals("/api/startsit")) {
                serveStartSit(exchange);
            } else if (path.equals("/api/advice")) {
                serveAdvice(exchange);
            } else if (path.equals("/api/live")) {
                serveLive(exchange);
            } else {
                sendJson(exchange, 404, "{\"error\":\"Not found\"}");
            }
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, "{\"error\":\"" + escape(exception.getMessage()) + "\"}");
        } catch (Exception exception) {
            exception.printStackTrace(System.err);
            sendJson(exchange, 500, "{\"error\":\"The server could not complete this request.\"}");
        } finally {
            exchange.close();
        }
    }

    /** Sends one of the HTML pages in the web folder (the dashboard or the privacy policy). */
    private static void servePage(HttpExchange exchange, String fileName) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Path page = Path.of("web", fileName);
        if (!Files.exists(page)) {
            sendJson(exchange, 500, "{\"error\":\"Page file is missing.\"}");
            return;
        }
        byte[] content = Files.readAllBytes(page);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, content.length);
        exchange.getResponseBody().write(content);
    }

    private static void servePlayers(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        String position = query.getOrDefault("pos", "ALL").toUpperCase(Locale.ROOT);
        if (!List.of("ALL", "QB", "RB", "WR", "TE", "K", "DEF").contains(position)) {
            throw new IllegalArgumentException("pos must be ALL, QB, RB, WR, TE, K, or DEF.");
        }
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        String search = query.getOrDefault("q", "");
        int limit = parseLimit(query.getOrDefault("limit", "500"));
        StatsSource requested = StatsSource.from(query.get("stats"));
        PlayerSnapshot snapshot = database.snapshot(requested);
        List<Player> matches = snapshot.getPlayers(position, search, format, limit);
        StringBuilder json = new StringBuilder("{\"season\":\"")
                .append(escape(database.getSeason()))
                .append("\",\"stats\":\"").append(snapshot.getSource().getLabel())
                .append("\",\"requestedStats\":\"").append(requested.getLabel())
                .append("\",\"statsNote\":\"").append(escape(database.getStatsNote(requested)))
                .append("\",\"week\":").append(database.getCurrentWeek())
                .append(",\"source\":\"").append(escape(database.getSource()))
                .append("\",\"note\":\"").append(escape(database.getDataNote()))
                .append("\",\"loading\":").append(database.isLoading())
                .append(",\"format\":\"").append(format.name())
                .append("\",\"count\":").append(matches.size()).append(",\"players\":[");
        for (int i = 0; i < matches.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendPlayer(json, matches.get(i), format);
        }
        json.append("]}");
        sendJson(exchange, 200, json.toString());
    }

    private static void servePlayer(HttpExchange exchange, String playerId) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        Player player = snapshotFor(query).findPlayer(playerId);
        if (player == null) {
            sendJson(exchange, 404, "{\"error\":\"Player not found\"}");
            return;
        }
        StringBuilder json = new StringBuilder();
        appendPlayer(json, player, format);
        sendJson(exchange, 200, json.toString());
    }

    private static void serveComparison(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        String firstId = query.get("a");
        String secondId = query.get("b");
        if (firstId == null || secondId == null) {
            throw new IllegalArgumentException("Provide both player IDs as a and b.");
        }
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        PlayerSnapshot snapshot = snapshotFor(query);
        Player first = snapshot.findPlayer(firstId);
        Player second = snapshot.findPlayer(secondId);
        if (first == null || second == null) {
            sendJson(exchange, 404, "{\"error\":\"One or both players were not found.\"}");
            return;
        }
        String winner = first.getRating(format) == second.getRating(format)
                ? "TIE" : first.getRating(format) > second.getRating(format)
                ? first.getId() : second.getId();
        StringBuilder json = new StringBuilder("{\"winner\":\"")
                .append(escape(winner)).append("\",\"players\":[");
        appendPlayer(json, first, format);
        json.append(',');
        appendPlayer(json, second, format);
        json.append("]}");
        sendJson(exchange, 200, json.toString());
    }

    private static void serveWaivers(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        PlayerSnapshot snapshot = snapshotFor(query);
        List<WaiverTarget> targets = snapshot.getWaiverTargets();
        StringBuilder json = new StringBuilder("{\"available\":")
                .append(snapshot.isTrendingAvailable())
                .append(",\"loading\":").append(database.isLoading())
                .append(",\"lookbackHours\":").append(PlayerDatabase.TRENDING_LOOKBACK_HOURS)
                .append(",\"format\":\"").append(format.name())
                .append("\",\"count\":").append(targets.size()).append(",\"targets\":[");
        for (int i = 0; i < targets.size(); i++) {
            WaiverTarget target = targets.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"adds\":").append(target.getAdds())
                    .append(",\"pickupVerdict\":\"").append(escape(target.getPickupVerdict(format)))
                    .append("\",\"pickupNote\":\"").append(escape(target.getPickupNote(format)))
                    .append("\",\"player\":");
            appendPlayer(json, target.getPlayer(), format);
            json.append('}');
        }
        json.append("]}");
        sendJson(exchange, 200, json.toString());
    }

    private static void serveTrade(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        List<String> giveIds = parseIds(query.getOrDefault("give", ""));
        List<String> getIds = parseIds(query.getOrDefault("get", ""));
        if (giveIds.isEmpty() && getIds.isEmpty()) {
            throw new IllegalArgumentException("Add at least one player with give or get.");
        }
        if (giveIds.size() > Trade.MAX_PLAYERS_PER_SIDE || getIds.size() > Trade.MAX_PLAYERS_PER_SIDE) {
            throw new IllegalArgumentException("Each side can have at most "
                    + Trade.MAX_PLAYERS_PER_SIDE + " players.");
        }
        PlayerSnapshot snapshot = snapshotFor(query);
        List<Player> give = new ArrayList<>();
        List<Player> get = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : giveIds) {
            if (!seen.add(id)) {
                throw new IllegalArgumentException("A player can only appear once in a trade.");
            }
            give.add(snapshot.findPlayer(id));
        }
        for (String id : getIds) {
            if (!seen.add(id)) {
                throw new IllegalArgumentException("A player can only appear once in a trade.");
            }
            get.add(snapshot.findPlayer(id));
        }
        if (give.contains(null) || get.contains(null)) {
            sendJson(exchange, 404, "{\"error\":\"One or more players were not found.\"}");
            return;
        }
        // The person's own roster (My roster tab), so the trade is judged against their team.
        List<Player> roster = new ArrayList<>();
        for (String id : parseIds(query.getOrDefault("roster", ""))) {
            Player player = snapshot.findPlayer(id);
            if (player != null && roster.size() < 30 && !roster.contains(player)) {
                roster.add(player);
            }
        }
        Trade trade = new Trade(give, get, format, database.getMatchups(), roster);
        StringBuilder json = new StringBuilder("{\"format\":\"").append(format.name())
                .append("\",\"verdict\":\"").append(escape(trade.getVerdict()))
                .append("\",\"summary\":\"").append(escape(trade.getSummary()))
                .append("\",\"reasons\":[");
        List<String> reasons = trade.getReasons();
        for (int i = 0; i < reasons.size(); i++) {
            json.append(i == 0 ? "" : ",").append('"').append(escape(reasons.get(i))).append('"');
        }
        json.append("],\"score\":").append(number(trade.getScore()))
                .append(",\"scoreLabel\":\"").append(escape(trade.getScoreLabel())).append("\",\"categories\":[");
        double[] categoryScores = trade.getCategoryScores();
        double[] weights = trade.getEffectiveWeights();
        for (int i = 0; i < Trade.CATEGORIES.length; i++) {
            if (weights[i] == 0.0) {
                continue;  // roster fit is skipped when there's no roster
            }
            json.append(json.charAt(json.length() - 1) == '[' ? "" : ",").append("{\"name\":\"").append(Trade.CATEGORIES[i])
                    .append("\",\"weight\":").append(Math.round(weights[i] * 100))
                    .append(",\"score\":").append(number(categoryScores[i])).append('}');
        }
        json.append("],\"hasRoster\":").append(trade.hasRoster())
                .append(",\"lineupBefore\":").append(number(trade.getLineupBefore()))
                .append(",\"lineupAfter\":").append(number(trade.getLineupAfter()))
                .append(",\"valueChange\":").append(number(trade.getValueChange()))
                .append(",\"give\":");
        appendTradeSide(json, give, trade.getGiveValue(), trade.getGiveRating(), format);
        json.append(",\"get\":");
        appendTradeSide(json, get, trade.getGetValue(), trade.getGetRating(), format);
        json.append('}');
        sendJson(exchange, 200, json.toString());
    }

    private static void appendTradeSide(StringBuilder json, List<Player> side, double totalValue,
            double totalRating, ScoringFormat format) {
        json.append("{\"totalValue\":").append(number(totalValue))
                .append(",\"totalRating\":").append(number(totalRating))
                .append(",\"players\":[");
        for (int i = 0; i < side.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"tradeValue\":").append(number(Trade.tradeValue(side.get(i), format)))
                    .append(",\"player\":");
            appendPlayer(json, side.get(i), format);
            json.append('}');
        }
        json.append("]}");
    }

    /** Your roster's fantasy-playoff schedule: each player's opponents and matchup grades by week. */
    private static void serveSchedule(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        List<String> ids = parseIds(query.getOrDefault("ids", ""));
        if (ids.size() > StartSitAdvisor.MAX_ROSTER) {
            throw new IllegalArgumentException("A roster can have at most "
                    + StartSitAdvisor.MAX_ROSTER + " players.");
        }
        PlayerSnapshot snapshot = snapshotFor(query);
        List<Player> roster = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            Player player = snapshot.findPlayer(id);
            if (player != null && seen.add(id)) {
                roster.add(player);
            }
        }
        Matchups matchups = database.getMatchups();
        PlayoffSchedule schedule = new PlayoffSchedule(roster, format, matchups);
        int[] weeks = schedule.getWeeks();
        StringBuilder json = new StringBuilder("{\"week\":").append(matchups.getWeek())
                .append(",\"loading\":").append(database.isLoading())
                .append(",\"weeks\":[");
        for (int col = 0; col < weeks.length; col++) {
            json.append(col == 0 ? "" : ",").append(weeks[col]);
        }
        json.append("],\"lineup\":[");
        for (int col = 0; col < weeks.length; col++) {
            json.append(col == 0 ? "" : ",").append(number(schedule.getLineupProjection(col)));
        }
        json.append("],\"notes\":[");
        List<String> notes = schedule.getNotes();
        for (int i = 0; i < notes.size(); i++) {
            json.append(i == 0 ? "" : ",").append('"').append(escape(notes.get(i))).append('"');
        }
        json.append("],\"players\":[");
        for (int row = 0; row < roster.size(); row++) {
            Player player = roster.get(row);
            json.append(row == 0 ? "" : ",").append("{\"id\":\"").append(escape(player.getId()))
                    .append("\",\"name\":\"").append(escape(player.getName()))
                    .append("\",\"position\":\"").append(escape(player.getPosition()))
                    .append("\",\"team\":\"").append(escape(player.getTeam()))
                    .append("\",\"outlook\":\"").append(schedule.getOutlook(row))
                    .append("\",\"games\":[");
            for (int col = 0; col < weeks.length; col++) {
                PlayoffSchedule.Cell cell = schedule.getCell(row, col);
                json.append(col == 0 ? "" : ",").append("{\"week\":").append(cell.getWeek())
                        .append(",\"opponent\":\"").append(escape(cell.getOpponent()))
                        .append("\",\"home\":").append(cell.isHome())
                        .append(",\"bye\":").append(cell.isBye())
                        .append(",\"grade\":\"").append(cell.getGrade())
                        .append("\",\"projected\":").append(number(cell.getProjected())).append('}');
            }
            json.append("]}");
        }
        json.append("]}");
        sendJson(exchange, 200, json.toString());
    }

    /** Your roster in, your best lineup and bench out, each with an explanation. */
    private static void serveLineup(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        List<String> ids = parseIds(query.getOrDefault("ids", ""));
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Add at least one player with ids.");
        }
        if (ids.size() > StartSitAdvisor.MAX_ROSTER) {
            throw new IllegalArgumentException("A roster can have at most "
                    + StartSitAdvisor.MAX_ROSTER + " players.");
        }
        PlayerSnapshot snapshot = snapshotFor(query);
        List<Player> roster = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            Player player = snapshot.findPlayer(id);
            // Skip repeats and players who are no longer in the feed instead of failing.
            if (player != null && seen.add(id)) {
                roster.add(player);
            }
        }
        Matchups matchups = database.getMatchups();
        List<StartSitCall> calls = StartSitAdvisor.buildLineup(
                roster, format, snapshot.getPositionRanks(format), matchups);
        Map<String, Integer> weekRanks = StartSitAdvisor.weeklyRanks(snapshot.getPlayers(), format, matchups);
        StringBuilder json = new StringBuilder("{\"week\":").append(database.getCurrentWeek())
                .append(",\"format\":\"").append(format.name())
                .append("\",\"hasSchedule\":").append(matchups.hasSchedule())
                .append(",\"missing\":").append(ids.size() - roster.size())
                .append(",\"calls\":[");
        appendCalls(json, calls, format, matchups, weekRanks);
        json.append("]}");
        sendJson(exchange, 200, json.toString());
    }

    /** Game-day live fantasy points, stats, and game scores for up to 25 players, from ESPN. */
    private static void serveLive(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        List<String> ids = parseIds(query.getOrDefault("ids", ""));
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Add at least one player with ids.");
        }
        if (ids.size() > LiveFeed.MAX_PLAYERS) {
            throw new IllegalArgumentException("Live stats can follow at most " + LiveFeed.MAX_PLAYERS + " players at once.");
        }
        // Names, teams, and positions come from the main player list; the live numbers from ESPN.
        PlayerSnapshot snapshot = database.snapshot(StatsSource.SLEEPER);
        List<Player> players = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            Player player = snapshot.findPlayer(id);
            if (player != null && seen.add(id)) {
                players.add(player);
            }
        }
        Map<String, String> espnIds = database.getEspnIds();
        LiveFeed.Report report = LIVE.lookUp(players, espnIds, database.getSeason(), database.getCurrentWeek());
        String note = espnIds.isEmpty()
                ? "ESPN's player list is still loading, so live stats will show in a minute."
                : report.getNote();
        StringBuilder json = new StringBuilder("{\"week\":").append(database.getCurrentWeek())
                .append(",\"season\":\"").append(escape(database.getSeason()))
                .append("\",\"format\":\"").append(format.name())
                .append("\",\"updatedAt\":").append(report.getUpdatedAt())
                .append(",\"refreshSeconds\":").append(LiveFeed.CACHE_MILLIS / 1000)
                .append(",\"note\":\"").append(escape(note))
                .append("\",\"players\":[");
        double total = 0.0;
        for (int index = 0; index < report.getLines().size(); index++) {
            LiveLine line = report.getLines().get(index);
            Player player = line.getPlayer();
            LiveGame game = line.getGame();
            total += line.getPoints(format);
            if (index > 0) {
                json.append(',');
            }
            json.append("{\"id\":\"").append(escape(player.getId()))
                    .append("\",\"name\":\"").append(escape(player.getName()))
                    .append("\",\"team\":\"").append(escape(player.getTeam()))
                    .append("\",\"position\":\"").append(escape(player.getPosition()))
                    .append("\",\"injuryStatus\":\"").append(escape(player.getInjuryStatus()))
                    .append("\",\"points\":").append(String.format(Locale.US, "%.2f", line.getPoints(format)))
                    .append(",\"projected\":").append(number(line.getProjected(format)))
                    .append(",\"hasStats\":").append(line.hasStats())
                    .append(",\"listed\":").append(line.isListedByEspn())
                    .append(",\"status\":\"").append(escape(line.getStatus()))
                    .append("\",\"stats\":[");
            List<String> statLine = line.getStatLine();
            for (int stat = 0; stat < statLine.size(); stat++) {
                json.append(stat > 0 ? "," : "").append('"').append(escape(statLine.get(stat))).append('"');
            }
            json.append("],\"game\":{\"state\":\"").append(game.getState().name())
                    .append("\",\"label\":\"").append(escape(game.getState().getLabel()))
                    .append("\",\"detail\":\"").append(escape(game.getDetail()))
                    .append("\",\"matchup\":\"").append(escape(game.getMatchupLabel()))
                    .append("\",\"opponent\":\"").append(escape(game.getOpponent()))
                    .append("\",\"home\":").append(game.isHome())
                    .append(",\"teamScore\":").append(game.getTeamScore())
                    .append(",\"opponentScore\":").append(game.getOpponentScore())
                    .append(",\"scoreLine\":\"").append(escape(game.getScoreLine()))
                    .append("\",\"kickoff\":\"").append(escape(game.getKickoff()))
                    .append("\"}}");
        }
        json.append("],\"total\":").append(String.format(Locale.US, "%.2f", total)).append('}');
        sendJson(exchange, 200, json.toString());
    }

    /** League-wide players to start this week: sleepers first, then starters with great matchups. */
    private static void serveStartSit(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        int limit = Math.min(40, parseLimit(query.getOrDefault("limit", "12")));
        PlayerSnapshot snapshot = snapshotFor(query);
        List<Player> players = snapshot.getPlayers();
        Matchups matchups = database.getMatchups();
        Map<String, Integer> seasonRanks = snapshot.getPositionRanks(format);
        Map<String, Integer> weekRanks = StartSitAdvisor.weeklyRanks(players, format, matchups);
        StringBuilder json = new StringBuilder("{\"week\":").append(database.getCurrentWeek())
                .append(",\"format\":\"").append(format.name())
                .append("\",\"source\":\"").append(escape(database.getSource()))
                .append("\",\"hasSchedule\":").append(matchups.hasSchedule())
                .append(",\"starts\":[");
        appendCalls(json, StartSitAdvisor.weeklyStarts(players, format, seasonRanks, weekRanks, matchups, limit),
                format, matchups, weekRanks);
        json.append("]}");
        sendJson(exchange, 200, json.toString());
    }

    /** Should I start this player this week? */
    private static void serveAdvice(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("GET")) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        ScoringFormat format = parseFormat(query.getOrDefault("format", DEFAULT_FORMAT));
        PlayerSnapshot snapshot = snapshotFor(query);
        Player player = snapshot.findPlayer(query.getOrDefault("id", ""));
        if (player == null) {
            sendJson(exchange, 404, "{\"error\":\"Player not found\"}");
            return;
        }
        Matchups matchups = database.getMatchups();
        Map<String, Integer> weekRanks = StartSitAdvisor.weeklyRanks(snapshot.getPlayers(), format, matchups);
        StartSitCall advice = StartSitAdvisor.advise(
                player, format, snapshot.getPositionRanks(format), weekRanks, matchups);
        StringBuilder json = new StringBuilder("{\"week\":").append(database.getCurrentWeek())
                .append(",\"format\":\"").append(format.name())
                .append("\",\"hasSchedule\":").append(matchups.hasSchedule())
                .append(",\"tier\":").append(StartSitAdvisor.starterTier(player.getPosition()))
                .append(",\"baseProjection\":").append(number(StartSitAdvisor.baseProjection(player, format)))
                .append(",\"matchupFactor\":").append(number(matchups.getMatchupFactor(player) * 100.0))
                .append(",\"advice\":");
        appendCalls(json, List.of(advice), format, matchups, weekRanks);
        Matchups.Game game = matchups.getGame(player.getTeam());
        json.append(",\"allowed\":");
        if (game != null && matchups.hasDefenseData()) {
            json.append("{\"perGame\":").append(number(matchups.getAllowedPerGame(game.getOpponent(), player.getPosition())))
                    .append(",\"leagueAverage\":").append(number(matchups.getLeagueAverage(player.getPosition())))
                    .append(",\"rank\":").append(matchups.getAllowedRank(game.getOpponent(), player.getPosition()))
                    .append(",\"teams\":").append(matchups.getTeamCount()).append('}');
        } else {
            json.append("null");
        }
        json.append('}');
        sendJson(exchange, 200, json.toString());
    }

    /** Each call with its player plus this week's game: opponent, day, matchup grade, and weekly rank. */
    private static void appendCalls(StringBuilder json, List<StartSitCall> calls, ScoringFormat format,
            Matchups matchups, Map<String, Integer> weekRanks) {
        for (int i = 0; i < calls.size(); i++) {
            StartSitCall call = calls.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"slot\":\"").append(escape(call.getSlot()))
                    .append("\",\"call\":\"").append(escape(call.getCall()))
                    .append("\",\"projected\":").append(number(call.getProjected()))
                    .append(",\"explanation\":\"").append(escape(call.getExplanation())).append('"');
            Player player = call.getPlayer();
            if (player == null) {
                json.append(",\"player\":null}");
                continue;
            }
            String opponent = "";
            String grade = "";
            String day = "";
            Matchups.Game game = matchups.getGame(player.getTeam());
            if (matchups.isOnBye(player.getTeam())) {
                opponent = "BYE";
            } else if (game != null) {
                opponent = (game.isHome() ? "vs " : "@ ") + game.getOpponent();
                day = game.getDayLabel();
                grade = matchups.hasDefenseData() ? matchups.getGrade(game.getOpponent(), player.getPosition()) : "";
            }
            json.append(",\"opponent\":\"").append(escape(opponent))
                    .append("\",\"gameDay\":\"").append(escape(day))
                    .append("\",\"matchupGrade\":\"").append(escape(grade))
                    .append("\",\"weekRank\":").append(weekRanks.getOrDefault(player.getId(), 0))
                    .append(",\"player\":");
            appendPlayer(json, player, format);
            json.append('}');
        }
    }

    /**
     * Runs a data refresh and logs anything that goes wrong. Without this, one crash (like running
     * out of memory) would silently stop every later refresh.
     */
    private static void refreshSafely() {
        try {
            database.refresh();
        } catch (Throwable problem) {
            System.err.println("Data refresh crashed: " + problem);
        }
    }

    /** The players for the stats source the request asks for (?stats=espn); Sleeper by default. */
    private static PlayerSnapshot snapshotFor(Map<String, String> query) {
        return database.snapshot(StatsSource.from(query.get("stats")));
    }

    private static List<String> parseIds(String value) {
        List<String> ids = new ArrayList<>();
        for (String part : value.split(",")) {
            if (!part.isBlank()) {
                ids.add(part.trim());
            }
        }
        return ids;
    }

    private static ScoringFormat parseFormat(String value) {
        try {
            return ScoringFormat.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "format must be STANDARD, HALF_PPR, FULL_PPR, or PPR.");
        }
    }

    private static int parseLimit(String value) {
        try {
            int limit = Integer.parseInt(value);
            if (limit < 1 || limit > 5000) {
                throw new IllegalArgumentException("limit must be between 1 and 5000.");
            }
            return limit;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("limit must be a whole number.");
        }
    }

    private static Map<String, String> parseQuery(String queryString) {
        Map<String, String> query = new HashMap<>();
        if (queryString == null || queryString.isEmpty()) {
            return query;
        }
        for (String pair : queryString.split("&")) {
            int separator = pair.indexOf('=');
            String key = separator < 0 ? pair : pair.substring(0, separator);
            String value = separator < 0 ? "" : pair.substring(separator + 1);
            query.put(decode(key), decode(value));
        }
        return query;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static void appendPlayer(StringBuilder json, Player player, ScoringFormat format) {
        json.append('{')
                .append("\"id\":\"").append(escape(player.getId())).append("\",")
                .append("\"name\":\"").append(escape(player.getName())).append("\",")
                .append("\"team\":\"").append(escape(player.getTeam())).append("\",")
                .append("\"position\":\"").append(escape(player.getPosition())).append("\",")
                .append("\"positionRank\":").append(player.getPositionRank(format)).append(',')
                .append("\"expertRank\":").append(player.getExpertRank(format)).append(',')
                .append("\"injuryStatus\":\"").append(escape(player.getInjuryStatus())).append("\",")
                .append("\"yearsExperience\":").append(player.getYearsExperience()).append(',')
                .append("\"rookie\":").append(player.isRookie()).append(',')
                .append("\"games\":").append(number(player.getGames())).append(',')
                .append("\"rating\":").append(number(player.getRating(format))).append(',')
                .append("\"floorRating\":").append(number(player.getFloorRating(format))).append(',')
                .append("\"ceilingRating\":").append(number(player.getCeilingRating(format))).append(',')
                .append("\"volatilityScore\":").append(number(player.getVolatilityScore())).append(',')
                .append("\"seasonPPG\":").append(number(player.getSeasonPpg(format))).append(',')
                .append("\"seasonPoints\":").append(String.format(Locale.US, "%.2f", player.getSeasonPoints(format))).append(',')
                .append("\"recentPointsPerGame\":").append(number(player.getRecentPpg(format))).append(',')
                .append("\"recentDataAvailable\":").append(player.hasRecentData()).append(',')
                .append("\"momentumDifference\":").append(number(player.getMomentumDifference(format))).append(',')
                .append("\"marketMomentum\":\"").append(player.getMarketMomentum(format)).append("\",")
                .append("\"verdict\":\"").append(player.getVerdict(format)).append("\",")
                .append("\"scoutTakeaway\":\"").append(escape(player.getScoutTakeaway(format))).append("\",")
                .append("\"receptions\":").append(number(player.getReceptions())).append(',')
                .append("\"touchdowns\":").append(number(player.getTouchdowns())).append(',')
                .append("\"turnovers\":").append(number(player.getTurnovers())).append(',')
                .append("\"opportunity\":").append(number(player.getOpportunity())).append(',')
                .append("\"opportunityLabel\":\"").append(escape(player.getOpportunityLabel())).append("\",")
                .append("\"weeklyVolatility\":").append(player.hasWeeklyVolatility()).append(',');
        appendWeekly(json, player.getWeeklyLog(), format);
        json.append('}');
    }

    /** Adds the week-by-week points (null for weeks not played) and the weekly summary. */
    private static void appendWeekly(StringBuilder json, WeeklyLog log, ScoringFormat format) {
        json.append("\"gamesPlayed\":").append(log.getGamesPlayed()).append(',')
                .append("\"bestWeek\":").append(number(log.getBestWeek(format))).append(',')
                .append("\"worstWeek\":").append(number(log.getWorstWeek(format))).append(',')
                .append("\"weeklySwing\":").append(number(log.getStandardDeviation(format))).append(',')
                .append("\"weekly\":[");
        for (int week = 1; week <= log.getWeeks(); week++) {
            if (week > 1) {
                json.append(',');
            }
            json.append(log.playedWeek(week) ? number(log.getPoints(week, format)) : "null");
        }
        json.append(']');
    }

    private static String number(double value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == '"') {
                escaped.append("\\\"");
            } else if (character == '\\') {
                escaped.append("\\\\");
            } else if (character == '\n') {
                escaped.append("\\n");
            } else if (character == '\r') {
                escaped.append("\\r");
            } else if (character == '\t') {
                escaped.append("\\t");
            } else if (character < 0x20) {
                escaped.append(String.format(Locale.US, "\\u%04x", (int) character));
            } else {
                escaped.append(character);
            }
        }
        return escaped.toString();
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        // The full player list is a few megabytes of JSON; gzip shrinks it several times over.
        String acceptEncoding = exchange.getRequestHeaders().getFirst("Accept-Encoding");
        if (bytes.length > 2048 && acceptEncoding != null && acceptEncoding.contains("gzip")) {
            ByteArrayOutputStream compressed = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
                gzip.write(bytes);
            }
            bytes = compressed.toByteArray();
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            exchange.getResponseHeaders().set("Vary", "Accept-Encoding");
        }
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
