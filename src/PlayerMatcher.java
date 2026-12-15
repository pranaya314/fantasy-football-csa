import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Matches an ESPN player to the same player's Sleeper ID, so ESPN stats can be shown for the
 * players the rest of the app already knows (photos, saved rosters, trades).
 *
 * It tries Sleeper's stored ESPN ID first, then the player's name and position (using the team
 * to break ties), and for team defenses the team abbreviation.
 */
public final class PlayerMatcher {
    private final Map<String, String> byEspnId = new HashMap<>();
    private final Map<String, List<String[]>> byName = new HashMap<>();
    private final Map<String, String> defenseByTeam = new HashMap<>();

    /** Records one Sleeper player. espnId may be empty. */
    public void add(String sleeperId, String espnId, String name, String position, String team) {
        if (position.equals("DEF")) {
            defenseByTeam.put(team, sleeperId);
            return;
        }
        if (!espnId.isEmpty()) {
            byEspnId.put(espnId, sleeperId);
        }
        byName.computeIfAbsent(nameKey(name, position), key -> new ArrayList<>())
                .add(new String[] {sleeperId, team});
    }

    /** The Sleeper ID for an ESPN player, or null if there's no confident match. */
    public String match(String espnId, String name, String position, String team) {
        if (position.equals("DEF")) {
            return defenseByTeam.get(team);
        }
        String byId = byEspnId.get(espnId);
        if (byId != null) {
            return byId;
        }
        List<String[]> candidates = byName.get(nameKey(name, position));
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        if (candidates.size() == 1) {
            return candidates.get(0)[0];
        }
        for (String[] candidate : candidates) {
            if (candidate[1].equals(team)) {
                return candidate[0];
            }
        }
        return null;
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
