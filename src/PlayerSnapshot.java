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
        this.source = source;
        this.players = Collections.unmodifiableList(new ArrayList<>(players));
        this.positionRanks = PlayerDatabase.rankByPosition(this.players);
        this.waiverTargets = Collections.unmodifiableList(new ArrayList<>(waiverTargets));
        this.trendingAvailable = trendingAvailable;
        // Each player remembers his own rank so it can be sent with him.
        for (Player player : this.players) {
            for (ScoringFormat format : ScoringFormat.values()) {
                player.setPositionRank(format, positionRanks.get(format).getOrDefault(player.getId(), 0));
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
