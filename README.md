# Fantasy Football Rookie Rater

A dependency-free Java 17 fantasy football rating demo with a Bootstrap 5 dashboard.
It loads active NFL quarterbacks, running backs, wide receivers, tight ends, kickers, and
team defenses plus season stats and every completed week's stats from Sleeper's public NFL
API. Click any player to see their stats and a week-by-week points chart. Player headshots
(and team logos for defenses) load from Sleeper's CDN, with initials shown if an image is
unavailable. If the feed is unavailable,
the app starts with a small labeled sample dataset.

## Run locally

```bash
javac -d out src/*.java
java -cp out Main
```

Open <http://localhost:8080>. The server uses Render's `PORT` environment variable when set.
Player and stat data is refreshed by the server every 30 minutes, and the dashboard polls
for updates every 15 minutes. While the server is still loading live data after it starts,
the dashboard shows a LOADING badge and checks again every 10 seconds. Java 17 or newer is required. No Python packages, Maven,
or Gradle are used.

## API

- `GET /api/health`
- `GET /api/players?pos=ALL&format=PPR` (`pos` can be `ALL`, `QB`, `RB`, `WR`, `TE`, `K`, or `DEF`).
  Each player includes `weekly`, their points in every completed week (`null` for weeks they
  didn't play), plus best week, worst week, and typical weekly swing.
- `GET /api/players/{sleeper-player-id}?format=HALF_PPR`
- `GET /api/compare?a={player-id}&b={player-id}&format=STANDARD`
- `GET /api/advice?id={sleeper-player-id}&format=PPR`: start or sit this player this week:
  `MUST START`, `START`, `BORDERLINE`, or `SIT`, with the projection, opponent, matchup grade,
  this week's position rank, and a detailed explanation
- `GET /api/lineup?ids={id},{id},...&format=PPR`: up to 20 roster players; returns the best
  lineup (QB, 2 RB, 2 WR, TE, FLEX, K, DEF) and the bench, each with this week's opponent and
  an explanation
- `GET /api/startsit?format=PPR&limit=12`: players to start this week: sleepers (ranked below
  starter level on the season but projected inside it this week) and starters with great matchups
- `GET /api/trade?give={id},{id}&get={id}&format=HALF_PPR`: up to 4 players per side; returns
  each player's trade value, each side's total, a verdict (`CLEAR WIN`, `SLIGHT WIN`,
  `FAIR TRADE`, `SLIGHT LOSS`, `CLEAR LOSS`, or `INCOMPLETE`), and a summary
- `GET /api/waivers?format=HALF_PPR`: Sleeper's most-added players from the last 24 hours,
  each with an add count, a pickup verdict (`PRIORITY ADD`, `SOLID PICKUP`, or `HYPE CHECK`),
  and a short note
- `GET /api/live?ids={id},{id},...&format=PPR`: game-day live stats for up to 25 players, from
  ESPN: fantasy points so far this week, ESPN's projection, a stat line ("8 catches (11 tgt),
  83 yds"), and the game (`PREGAME`, `LIVE`, `FINAL`, `BYE`, or `NO_GAME`, with the score, clock,
  opponent, and kickoff time), plus the total. Answers are cached for 30 seconds.

Every endpoint also accepts `stats=sleeper` (the default) or `stats=espn` to choose where stats
and fantasy points come from. The website has a Sleeper / ESPN switch in the top bar and
remembers the choice.

Scoring formats: `STANDARD`, `HALF_PPR`, `FULL_PPR`, and `PPR` (`PPR` is a full-PPR alias).
Full PPR is the default, and the dashboard remembers the format each person picks. Every player
includes `positionRank`, their rank by rating among players at the same position (`WR12`) in the
selected format. Player queries also accept `q` and
`limit`. The API returns season PPG, recent completed-three-week PPG, momentum, a
0.0–99.9 rating, floor/ceiling ratings, volatility, verdict, and an explanation.

## Tests

```bash
javac -d out src/*.java test/*.java
java -cp out ModelTests
```

To run the server against local mocks, set `SLEEPER_API_URL`, `SLEEPER_SCHEDULE_URL`,
`ESPN_API_URL`, and `ESPN_SCOREBOARD_URL` (for example `SLEEPER_API_URL=http://localhost:9000/v1
SLEEPER_SCHEDULE_URL=http://localhost:9000/schedule ESPN_API_URL=http://localhost:9000/espn
ESPN_SCOREBOARD_URL=http://localhost:9000/scoreboard java -cp out Main`).

## Accounts (Supabase)

The **Log in** button in the top bar lets people create an account with an email and password.
While logged in, the roster, Live list, scoring format, stats source, and last Start / Sit player
save to their account automatically, so they come back on any device. Logging out clears them from
that browser. Without an account, the site still remembers these in the browser as before.

Accounts use [Supabase](https://supabase.com) (free plan), which handles sign-up, log-in, and
password hashing. The website talks to Supabase directly; the Java server is unchanged. Each
account has one row in the `user_data` table (`user_id`, `data` as JSON, `updated_at`), and Row
Level Security policies only let a logged-in user read or change their own row. The project URL
and publishable key in `web/index.html` are safe to be public because of those policies.
Email confirmation is turned off in Supabase so new accounts can log in right away.

**Continue with Google** also works. It uses a free Google Cloud OAuth client (project
"Fantasy Football CSA") connected to Supabase's Google provider. Google sends people back to
`https://fantasy-football-csa.onrender.com`, which is set as the Site URL and an allowed redirect
URL in Supabase. Google requires a privacy policy, which is at `/privacy` (`web/privacy.html`).

Note: Supabase pauses free projects after about a week with no activity. If log-in stops
working, open the project in the Supabase dashboard and restore it.

## Render deployment

Create a Render Web Service from this repository and choose **Docker**. The included
Dockerfile compiles with JDK 17 and starts the server on Render's assigned port. The
server starts with labeled sample players, then loads live data in the background so
an unavailable or slow Sleeper API does not block Render's health check.

## AP CSA concepts

- **Inheritance:** `Player` is extended by the QB, RB, WR, TE, `Kicker`, and `Defense` classes.
- **Polymorphism:** each subclass implements its own position adjustment, volatility estimate,
  and opportunity label, and `Kicker`/`Defense` override `getPointsScale()` because they score
  fewer points.
- **2D arrays:** `WeeklyLog` stores a player's season as `double[week][scoringFormat]` and
  traverses it to find the average, standard deviation, best week, and worst week. With four or
  more games, volatility comes from those real weekly swings.
- **Encapsulation:** player data is private and exposed through methods.
- **ArrayList algorithms:** the database filters and sorts player collections.
- **Comparable:** `Player` implements `Comparable<Player>` for rating-based sorting, and
  `WaiverTarget` implements `Comparable<WaiverTarget>` to sort pickups by add count.
- **Composition:** a `WaiverTarget` has a `Player` plus its add count, and uses the player's
  rating and momentum to decide its pickup verdict.
- **Linear search:** `PlayerDatabase.findPlayer` matches Sleeper's trending player IDs to players,
  and `Trade` searches both sides for the best player in the deal.
- **Arrays:** `StartSitAdvisor` fills a `String[]` of lineup slots with a parallel `Player[]` of
  starters, choosing the best healthy player for each slot in order.
- **Start / sit with matchups:** a player's weekly projection is 70% his season average plus 30%
  his last three weeks (so one bad game can't sink him), then multiplied by a matchup factor:
  the fantasy points this week's opponent allows to his position divided by the league average,
  capped at plus or minus 25%. `Matchups` keeps those numbers in a 2D array
  (`allowedPerGame[team][position]`) built from Sleeper's weekly team-defense stats, and reads
  this week's games and byes from Sleeper's schedule (`api.sleeper.com/schedule/nfl/regular/{season}`).
  Players in the top half of their position on the season are never told to sit unless they're
  hurt or on bye.
- **Two stats sources (Sleeper or ESPN):** `StatsSource` is an enum, and `PlayerDatabase` keeps a
  `PlayerSnapshot` for each. `EspnFeed` reads ESPN's public (undocumented) fantasy API, one
  request per position (every player ESPN lists, about 1,070), using ESPN's default PPR
  scoring (including ESPN's own kicker and D/ST scoring). Season totals come from ESPN's own
  season row, so they include games already played this week, just like ESPN. Half PPR and
  standard come from taking receptions back out, which matches ESPN's "Points Half PPR" and
  "Points Non-PPR" exactly. ESPN mode includes every active player (anyone ESPN doesn't list has no
  ESPN stats). Position ranks copy ESPN's Scoring Leaders page for each scoring type
  (`EspnFeed.rankLikeLeaders`): everyone ESPN lists at that position, sorted by season points,
  ties going to the player on more ESPN rosters (`ownership.percentOwned`). This was checked
  against ESPN's own leaderboard for every position and scoring type. (ESPN's
  `ratings["0"].positionalRanking` isn't used because it lags behind, especially for kickers and
  defenses.) ESPN mode also adds ESPN experts' consensus rank for the coming week
  (`rankings[week]`, `averageRank`). Ranks update with every 30-minute refresh. The board's
  default "Rank" sort lists each position in rank order (and everyone by season points).
  `PlayerMatcher` matches each ESPN player to the Sleeper player by ESPN ID, then by name and
  position (team breaks ties), then by nickname (same last name, position, and team, like ESPN's
  "Bam Knight" for Zonovan Knight), and defenses by team, so photos, saved rosters, and trades
  work with either source. Sleeper's stored ESPN ID is sometimes wrong (it gave Tyler Conklin's
  to Ryan Izzo), so an ID match loses to a clear match on the real name. Fullbacks ("FB") count as
  RBs and two-way players (Travis Hunter, a "DB") use their fantasy position, as on ESPN. The player list, NFL schedule, matchup data, and waiver-wire
  trending adds always come from Sleeper. If ESPN can't be reached, the site shows Sleeper's stats
  with a note.
- **Live game day:** the Live tab follows players during games. `LiveFeed` asks ESPN's fantasy
  API for just the players being followed (`filterIds`, this week's `scoringPeriodId`) and reads
  ESPN's public NFL scoreboard (`site.api.espn.com/.../nfl/scoreboard`) for each game's score
  and clock. `GameState` is an enum (`PREGAME`, `LIVE`, `FINAL`, `BYE`, `NO_GAME`); `LiveGame`
  is one team's game; `LiveLine` uses composition (it has a `Player` and a `LiveGame`) and picks
  a stat line for the player's position with a `switch`. `LiveFeed.Fetcher` is an interface, so
  the tests swap in fake ESPN answers and a fake clock. Answers are cached for 30 seconds
  (a `HashMap` keyed by week and ESPN ID), so lots of visitors still mean at most one ESPN
  request per player every 30 seconds. If ESPN stops answering, the last numbers stay up with a
  note. The page updates every 30 seconds while the tab is open and pauses while the browser
  tab is hidden. The follow list is saved in the browser, and "Add my roster" brings in the
  Start / Sit roster.
- **Playoff schedule:** `PlayoffSchedule` keeps a 2D array `Cell[player][week]` with each roster
  player's opponent, matchup grade and projection for the fantasy playoffs (Weeks 15-17, or what's
  left of them). `Matchups` now also stores later weeks' games from Sleeper's schedule, so it can
  spot playoff byes. It also gives each player an outlook (Great to Very tough) and builds your best
  lineup's projection for each week. API: `GET /api/schedule?ids=...&format=PPR`; shown on the My
  roster tab.
- **Injured players:** `Player.isUnavailable()` reads Sleeper's injury report (Out, IR, Doubtful,
  PUP, Suspended; Questionable still counts as able to play). Unavailable players keep their
  season rating but get the verdict `OUT THIS WEEK` on every tab, matching Start / Sit. The injury
  report is downloaded again on every 30-minute refresh, so a player who is activated gets his
  normal verdict back automatically.
- **Typo-tolerant search:** `NameSearch` finds players by initials ("JSN"), ignores punctuation
  ("Ja'Marr"), and accepts small typos using Levenshtein edit distance, computed with a 2D array.
- **Trade analyzer:** `Trade` keeps two `ArrayList<Player>` sides and loops over them to total
  each side's trade value. A player's trade value is their rating above
  `getReplacementRating()` (a waiver-level player at their position, overridden by
  `Quarterback`, `Kicker`, and `Defense`), curved with `Math.pow(..., 1.5)` so stars count extra. `Trade.getReasons()` explains every
  verdict in plain English, most important first: the value gap, who gets the best player, injured
  players, hot or cold players (last 3 weeks vs the season), roster spots, positions changing hands,
  and a bottom line. The API sends these as `reasons`. Each trade also gets a **trade score out of
  100** (50 = even), and the verdict comes from that score. Six categories, scored from your side:
  projected points this week 25% (season, last 3 weeks and matchup; a side's 2nd, 3rd and 4th
  players count 30%, 15%, 5%, since only starters score), roster fit 25% (how your best starting
  lineup's projection changes, using the players on the My roster tab; skipped when the roster is
  empty), player value 20% (season trade value), recent form 10%, health 10%, and consistency 10%.
  It is all plain formulas, so it costs nothing to run.

Ratings and weekly ranges are educational estimates based on public historical/current
stats, not official projections or guarantees. The current public feed does not supply
every advanced statistic or proprietary projection model.
