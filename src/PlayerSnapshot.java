import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One complete set of players built from one stats source (Sleeper or ESPN): the players,
 * their position ranks for every scoring format, and the waiver-wire targets. The server keeps
 * one snapshot per source and each request picks one.
 */
public final class PlayerSnapshot {
    private final StatsSource source;
    private final List<Player> players;
    private final Map<ScoringFormat, Map<String, Integer>> positionRanks;
    private final List<WaiverTarget> waiverTargets;
    private final boolean trendingAvailable;

    public PlayerSnapshot(StatsSource source, List<Player> players, List<WaiverTarget> waiverTargets,
            boolean trendingAvailable) {
        this(source, players, waiverTargets, trendingAvailable, null, null);
    }

    /**
     * @param espnRanks   ESPN's own season position ranks (its PPR rank), or null to rank by the
     *                    app's rating (Sleeper)
     * @param expertRanks ESPN experts' consensus average rank for this week, {PPR, STANDARD}, or null
     */
    public PlayerSnapshot(StatsSource source, List<Player> players, List<WaiverTarget> waiverTargets,
            boolean trendingAvailable, Map<String, Integer> espnRanks, Map<String, double[]> expertRanks) {
        this.source = source;
        this.players = Collections.unmodifiableList(new ArrayList<>(players));
        this.positionRanks = espnRanks == null
                ? PlayerDatabase.rankByPosition(this.players)
                : rankLikeEspn(this.players, espnRanks);
        if (expertRanks != null) {
            setExpertRanks(this.players, expertRanks);
        }
        this.waiverTargets = Collections.unmodifiableList(new ArrayList<>(waiverTargets));
        this.trendingAvailable = trendingAvailable;
        // Each player remembers his own rank so it can be sent with him.
        for (Player player : this.players) {
            for (ScoringFormat format : ScoringFormat.values()) {
                player.setPositionRank(format, positionRanks.get(format).getOrDefault(player.getId(), 0));
            }
        }
    }

    /**
     * Ranks players the way ESPN does: by total fantasy points at each position. In full PPR,
     * ESPN's scoring, each player gets ESPN's own rank number wherever ESPN provides one.
     */
    static Map<ScoringFormat, Map<String, Integer>> rankLikeEspn(List<Player> playerList, Map<String, Integer> espnRanks) {
        Map<ScoringFormat, Map<String, Integer>> result = new java.util.EnumMap<>(ScoringFormat.class);
        for (ScoringFormat format : ScoringFormat.values()) {
            ArrayList<Player> played = new ArrayList<>();
            for (Player player : playerList) {
                if (player.getGames() > 0.0) {
                    played.add(player);
                }
            }
            played.sort(Comparator.comparingDouble((Player player) -> totalPoints(player, format)).reversed());
            Map<String, Integer> ranks = new HashMap<>();
            Map<String, Integer> counts = new HashMap<>();
            for (Player player : played) {
                ranks.put(player.getId(), counts.merge(player.getPosition(), 1, Integer::sum));
            }
            if (format == ScoringFormat.PPR || format == ScoringFormat.FULL_PPR) {
                for (Player player : playerList) {
                    Integer espnRank = espnRanks.get(player.getId());
                    if (espnRank != null && espnRank > 0) {
                        ranks.put(player.getId(), espnRank);
                    }
                }
            }
            result.put(format, ranks);
        }
        return result;
    }

    private static double totalPoints(Player player, ScoringFormat format) {
        return player.getSeasonPointsPerGame(format) * player.getGames();
    }

    /**
     * Turns ESPN experts' average ranks into this week's position ranks (lowest average = 1).
     * Standard uses ESPN's standard rankings; half and full PPR use its PPR rankings.
     */
    static void setExpertRanks(List<Player> playerList, Map<String, double[]> expertRanks) {
        for (ScoringFormat format : ScoringFormat.values()) {
            int column = format == ScoringFormat.STANDARD ? 1 : 0;
            ArrayList<Player> ranked = new ArrayList<>();
            for (Player player : playerList) {
                double[] averages = expertRanks.get(player.getId());
                if (averages != null && averages[column] > 0.0) {
                    ranked.add(player);
                } else {
                    player.setExpertRank(format, 0);
                }
            }
            ranked.sort(Comparator.comparingDouble((Player player) -> expertRanks.get(player.getId())[column]));
            Map<String, Integer> counts = new HashMap<>();
            for (Player player : ranked) {
                player.setExpertRank(format, counts.merge(player.getPosition(), 1, Integer::sum));
            }
        }
    }

    public StatsSource getSource() {
        return source;
    }

    public List<Player> getPlayers() {
        return players;
    }

    public int size() {
        return players.size();
    }

    /** Players at a position (or ALL) matching a search, best name matches first, then by rating. */
    public List<Player> getPlayers(String position, String search, ScoringFormat format, int limit) {
        String normalizedPosition = position == null ? "ALL" : position.toUpperCase(Locale.ROOT);
        String query = search == null ? "" : search.trim();
        ArrayList<Player> matches = new ArrayList<>();
        Map<String, Integer> matchScores = new HashMap<>();
        for (Player player : players) {
            boolean positionMatch = normalizedPosition.equals("ALL")
                    || normalizedPosition.equals(player.getPosition());
            if (!positionMatch) {
                continue;
            }
            int score = query.isEmpty() ? 1 : NameSearch.score(player.getName(), player.getTeam(), query);
            if (score > 0) {
                matches.add(player);
                matchScores.put(player.getId(), score);
            }
        }
        matches.sort(Comparator.comparingInt((Player player) -> matchScores.get(player.getId()))
                .thenComparingDouble(player -> player.getRating(format)).reversed());
        return matches.subList(0, Math.min(Math.max(0, limit), matches.size()));
    }

    public Player findPlayer(String id) {
        return PlayerDatabase.findPlayer(players, id);
    }

    public Map<String, Integer> getPositionRanks(ScoringFormat format) {
        return positionRanks.getOrDefault(format, Collections.emptyMap());
    }

    public List<WaiverTarget> getWaiverTargets() {
        return waiverTargets;
    }

    public boolean isTrendingAvailable() {
        return trendingAvailable;
    }
}
