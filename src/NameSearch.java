import java.util.Locale;

/**
 * Forgiving player-name search, so "jsn", "jamarr chase" and "jammar chase" all find the
 * right player.
 *
 * Scores: 4 = the name contains the search, 3 = the search is the player's initials,
 * 2 = every word starts a word in the name, 1 = every word is a close spelling of a word in
 * the name (edit distance), 0 = no match.
 */
public final class NameSearch {
    private NameSearch() {
    }

    public static int score(String name, String team, String query) {
        String search = normalize(query);
        if (search.isEmpty()) {
            return 4;
        }
        String full = normalize(name);
        if (full.contains(search)) {
            return 4;
        }
        if (search.length() <= 3 && team.equalsIgnoreCase(search)) {
            return 4;
        }
        String[] nameWords = full.split(" ");
        String[] searchWords = search.split(" ");
        if (searchWords.length == 1 && search.length() >= 2 && search.equals(initials(nameWords))) {
            return 3;
        }
        boolean allPrefixes = true;
        boolean allClose = true;
        for (String word : searchWords) {
            boolean prefix = false;
            boolean close = false;
            for (String nameWord : nameWords) {
                if (nameWord.startsWith(word)) {
                    prefix = true;
                }
                if (word.length() >= 4 && editDistance(word, nameWord) <= allowedTypos(word)) {
                    close = true;
                }
            }
            allPrefixes = allPrefixes && prefix;
            allClose = allClose && (prefix || close);
        }
        if (allPrefixes) {
            return 2;
        }
        return allClose ? 1 : 0;
    }

    /** Lower case, hyphens to spaces, and no punctuation: "Ja'Marr Smith-Njigba" -> "jamarr smith njigba". */
    static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('-', ' ');
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c) || c == ' ') {
                clean.append(c);
            }
        }
        return clean.toString().trim().replaceAll("\\s+", " ");
    }

    private static String initials(String[] words) {
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty()) {
                result.append(word.charAt(0));
            }
        }
        return result.toString();
    }

    private static int allowedTypos(String word) {
        return word.length() >= 5 ? 2 : 1;
    }

    /**
     * Levenshtein distance: the fewest single-letter insertions, deletions, or swaps that turn
     * one word into the other. distance[i][j] holds the answer for the first i letters of a and
     * the first j letters of b.
     */
    static int editDistance(String a, String b) {
        int[][] distance = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            distance[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            distance[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int swap = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                distance[i][j] = Math.min(Math.min(
                        distance[i - 1][j] + 1,          // delete a letter
                        distance[i][j - 1] + 1),         // insert a letter
                        distance[i - 1][j - 1] + swap);  // keep or swap a letter
            }
        }
        return distance[a.length()][b.length()];
    }
}
