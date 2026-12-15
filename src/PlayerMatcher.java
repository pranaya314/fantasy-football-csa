import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Matches an ESPN player to the same player's Sleeper ID, so ESPN stats can be shown for the
 * players the rest of the app already knows (photos, saved rosters, trades).
 *
 * It tries Sleeper's stored ESPN ID first, then the player's name and position (using the team
 * to break ties), then a nickname check (same last name, position, and team), and for team
 * defenses the team abbreviation. Sleeper's stored ESPN ID is occasionally wrong (it once gave
 * Tyler Conklin's ESPN ID to Ryan Izzo), so an ID match loses to a clear match on the real name.
 */
public final class PlayerMatcher {
    private final Map<String, String> byEspnId = new HashMap<>();
    private final Map<String, List<String[]>> byName = new HashMap<>();
    private final Map<String, String> nameKeyById = new HashMap<>();
    private final Map<String, List<String>> byLastName = new HashMap<>();
    private final Map<String, String> defenseByTeam = new HashMap<>();

    /** Records one active Sleeper player. espnId may be empty. */
    public void add(String sleeperId, String espnId, String name, String position, String team) {
        add(sleeperId, espnId, name, position, team, true);
    }

    /** Records one Sleeper player. Inactive players only match when no active player fits. */
    public void add(String sleeperId, String espnId, String name, String position, String team, boolean active) {
        if (position.equals("DEF")) {
            defenseByTeam.put(team, sleeperId);
            return;
        }
        if (!espnId.isEmpty()) {
            byEspnId.put(espnId, sleeperId);
        }
        String key = nameKey(name, position);
        nameKeyById.put(sleeperId, key);
        byName.computeIfAbsent(key, ignored -> new ArrayList<>())
                .add(new String[] {sleeperId, team, active ? "active" : "inactive"});
        // Only players without a stored ESPN ID can be matched by nickname.
        if (active && espnId.isEmpty()) {
            byLastName.computeIfAbsent(lastNameKey(name, position, team), ignored -> new ArrayList<>()).add(sleeperId);
        }
    }

    /** The Sleeper ID for an ESPN player, or null if there's no confident match. */
    public String match(String espnId, String name, String position, String team) {
        if (position.equals("DEF")) {
            return defenseByTeam.get(team);
        }
        String key = nameKey(name, position);
        String byId = byEspnId.get(espnId);
        String byNameMatch = matchByName(key, team);
        if (byId != null) {
            // Different names and a clear match on ESPN's name means Sleeper stored the wrong ID.
            boolean wrongId = byNameMatch != null && !byNameMatch.equals(byId) && !key.equals(nameKeyById.get(byId));
            return wrongId ? byNameMatch : byId;
        }
        if (byNameMatch != null) {
            return byNameMatch;
        }
        // A nickname, like ESPN's "Bam Knight" for Sleeper's Zonovan Knight: same last name,
        // position, and team, but only if exactly one player fits.
        List<String> sameLastName = byLastName.get(lastNameKey(name, position, team));
        return sameLastName != null && sameLastName.size() == 1 ? sameLastName.get(0) : null;
    }

    /** The one player with this name (active players first; the team breaks ties), or null. */
    private String matchByName(String key, String team) {
        List<String[]> candidates = byName.get(key);
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        List<String[]> active = new ArrayList<>();
        for (String[] candidate : candidates) {
            if (candidate[2].equals("active")) {
                active.add(candidate);
            }
        }
        List<String[]> pool = active.isEmpty() ? candidates : active;
        if (pool.size() == 1) {
            return pool.get(0)[0];
        }
        String found = null;
        for (String[] candidate : pool) {
            if (candidate[1].equals(team)) {
                if (found != null) {
                    return null;  // still a tie, so don't guess
                }
                found = candidate[0];
            }
        }
        return found;
    }

    /** "knight|RB|ARI": last name (no suffix), position, and team. */
    static String lastNameKey(String name, String position, String team) {
        String[] words = nameKey(name, position).split("\\|")[0].split(" ");
        return words[words.length - 1] + "|" + position + "|" + team;
    }

    /** "jamarr chase|WR": lower case, no punctuation, and no Jr./Sr./II/III suffix. */
    static String nameKey(String name, String position) {
        String[] words = NameSearch.normalize(name).split(" ");
        StringBuilder key = new StringBuilder();
        for (String word : words) {
            if (word.matches("jr|sr|ii|iii|iv|v")) {
                continue;
            }
            if (key.length() > 0) {
                key.append(' ');
            }
            key.append(word);
        }
        return key + "|" + position;
    }
}
