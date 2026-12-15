/**
 * One team's game this week, seen from that team's side: the opponent, the score, and the
 * clock. Built from ESPN's public NFL scoreboard.
 */
public final class LiveGame {
    private final String team;
    private final String opponent;
    private final boolean home;
    private final int teamScore;
    private final int opponentScore;
    private final GameState state;
    private final String detail;
    private final String kickoff;

    /**
     * @param detail  ESPN's short status, like "11:40 - 4th", "Halftime", or "Final/OT"
     * @param kickoff the start time in ISO-8601 (UTC), so each visitor's browser can show it in local time
     */
    public LiveGame(String team, String opponent, boolean home, int teamScore, int opponentScore,
            GameState state, String detail, String kickoff) {
        this.team = team;
        this.opponent = opponent;
        this.home = home;
        this.teamScore = teamScore;
        this.opponentScore = opponentScore;
        this.state = state;
        this.detail = detail;
        this.kickoff = kickoff;
    }

    /** A team with no game this week. */
    public static LiveGame bye(String team) {
        return new LiveGame(team, "", false, 0, 0, GameState.BYE, "Bye week", "");
    }

    /** A player with no team (a free agent), or a week ESPN's scoreboard couldn't be read. */
    public static LiveGame none(String team, String detail) {
        return new LiveGame(team, "", false, 0, 0, GameState.NO_GAME, detail, "");
    }

    public String getTeam() {
        return team;
    }

    public String getOpponent() {
        return opponent;
    }

    public boolean isHome() {
        return home;
    }

    public int getTeamScore() {
        return teamScore;
    }

    public int getOpponentScore() {
        return opponentScore;
    }

    public GameState getState() {
        return state;
    }

    public String getDetail() {
        return detail;
    }

    public String getKickoff() {
        return kickoff;
    }

    /** "vs PIT" at home, "@ PIT" away. */
    public String getMatchupLabel() {
        if (opponent.isEmpty()) {
            return "";
        }
        return (home ? "vs " : "@ ") + opponent;
    }

    /** "JAX 20, PIT 9" once the game has started; empty before kickoff or on a bye. */
    public String getScoreLine() {
        if (state != GameState.LIVE && state != GameState.FINAL) {
            return "";
        }
        return team + " " + teamScore + ", " + opponent + " " + opponentScore;
    }
}
