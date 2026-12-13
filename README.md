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
- `GET /api/lineup?ids={id},{id},...&format=PPR`: up to 20 roster players; returns the best
  lineup (QB, 2 RB, 2 WR, TE, FLEX, K, DEF) and the bench, each with a projection and a
  detailed start or bench explanation
- `GET /api/startsit?format=PPR&limit=6`: league-wide start calls (lower-ranked players who are
  heating up) and sit calls (starter-level players who have cooled off or are listed as
  Questionable or Doubtful), each with an explanation
- `GET /api/trade?give={id},{id}&get={id}&format=HALF_PPR`: up to 4 players per side; returns
  each player's trade value, each side's total, a verdict (`CLEAR WIN`, `SLIGHT WIN`,
  `FAIR TRADE`, `SLIGHT LOSS`, `CLEAR LOSS`, or `INCOMPLETE`), and a summary
- `GET /api/waivers?format=HALF_PPR`: Sleeper's most-added players from the last 24 hours,
  each with an add count, a pickup verdict (`PRIORITY ADD`, `SOLID PICKUP`, or `HYPE CHECK`),
  and a short note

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

To run the server against a local mock of Sleeper's API, set `SLEEPER_API_URL`
(for example `SLEEPER_API_URL=http://localhost:9000/v1 java -cp out Main`).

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
- **Start / sit:** each player's weekly outlook is 60% their last three weeks plus 40% their
  season average; the explanations combine position rank, recent form, consistency from the
  `WeeklyLog`, workload, and injury status.
- **Trade analyzer:** `Trade` keeps two `ArrayList<Player>` sides and loops over them to total
  each side's trade value. A player's trade value is their rating above
  `getReplacementRating()` (a waiver-level player at their position, overridden by
  `Quarterback`, `Kicker`, and `Defense`), curved with `Math.pow(..., 1.5)` so stars count extra.

Ratings and weekly ranges are educational estimates based on public historical/current
stats, not official projections or guarantees. The current public feed does not supply
every advanced statistic or proprietary projection model.
