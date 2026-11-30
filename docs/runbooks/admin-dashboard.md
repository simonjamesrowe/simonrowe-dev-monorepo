# Admin dashboard (`/admin/dashboard`)

One page for the owner: uptime of every public hostname, the reading pipeline (articles in,
articles summarised), and Dependency-Track's findings. Each panel has its own endpoint under
`/api/admin/dashboard` (admin role) and loads and fails on its own, so one slow source holds up
nothing. Code: `backend/src/main/java/com/simonrowe/dashboard/`,
`frontend/src/pages/admin/DashboardAdmin.tsx` and `frontend/src/pages/admin/dashboard/`.

| Panel | Endpoint | Source |
|---|---|---|
| Public hostnames | `GET /uptime?days=` (1 to 120) | `uptime_hours`, written by the in-stack prober; outage issues from GitHub |
| Articles per week | `GET /content-flow?weeks=` (1 to 52) | `aggregated_articles.fetchedAt`, `article_summaries.completedAt`, `listening_history.firstListenedAt` |
| Dependencies and vulnerabilities | `GET /vulnerabilities` | Dependency-Track 5 API |
| Endpoints by p95 | `GET /latency?days=` (1 to 30, page asks for 7) | `latency_hours`, written by the in-process request timer |
| Themes | `GET /themes?days=` (1 to 365, page asks for 30) | `article_themes`, written by `ArticleThemeSweep` |

Still to come: Amplitude visitors, which needs the project's secret key in `.env` (the browser
key, `VITE_AMPLITUDE_API_KEY`, can only send events).

## Uptime: why the backend probes

The off-Pi heartbeat (`prod-heartbeat.yml`) is set to run every 15 minutes, but GitHub runs
scheduled workflows when it has capacity: 292 runs in total by 26 November 2026, three to five
a day. That works as a last alarm and not as an uptime figure. So `UptimeProber` requests each
hostname in `dashboard.uptime.targets` once a minute, out through the internet and back in
through Cloudflare, pinggy and nginx, and a pass means the whole way in works. The URLs match
`scripts/prod-heartbeat.sh`. A probe passes on a `200` only; redirects are not followed.

- **Results are hourly counts**, one `uptime_hours` document per hostname per UTC hour, updated
  with `$inc`. A TTL index (`V068CreateUptimeHourIndexes`) expires them after 120 days. The
  collection is not backed up: losing it costs history only.
- **Minutes the prober missed are unknown, not up.** When the backend or the Pi is down nothing
  probes. A day with over an hour unprobed and no failures is drawn hatched ("not fully probed");
  an hour or more of failed probes is red; any failure is amber.
- **Days are cut in `Europe/London`.** London's offsets are whole hours, so UTC hours never
  straddle a London day. The October clock change makes one 25-hour day, which is counted as such.
- **On by default only in production**: `DASHBOARD_UPTIME_ENABLED` is `false` in
  `application.yml` and `true` in `docker-compose.prod.yml`, so a laptop's backend does not add
  its own requests to the production nginx logs.
- **Cost**: nine requests a minute through the tunnel, about 13,000 nginx log lines a day, roughly
  80 MB a month of the Grafana Cloud logs allowance (under 0.2%).
- It uses the JDK `HttpClient`, not Spring's `RestClient`, so the probes create no traces.

The **outage list** is the `prod-down` issues the heartbeat opens and closes, read anonymously
from GitHub and cached for five minutes (with an ETag, so an unchanged list costs nothing
against the 60-an-hour anonymous limit it shares with the `/status` changelog). If GitHub cannot
be read, the last list is served; with nothing cached, the panel says the list is unavailable.

## Articles per week

Arrived counts every aggregated article by `fetchedAt`, hidden ones included. Summarised counts
each **article** once, in the week its **first** `READY` summary finished: raising
`SUMMARY_FORMAT_VERSION` writes a second summary for the same article, and counting summaries
would count it twice.

## Listening history

The playlist forgets: a listened item expires 30 days after `listenedAt` (V056's TTL), "Clear
listened" deletes them all, and a second listen overwrites `listenedAt`. So
`PlaylistService.markListened` also upserts one `listening_history` row per piece of content
(`ListeningRecord`, `_id` `<TYPE>:<contentId>`, the playlist's key) with `$min firstListenedAt`,
`$max lastListenedAt` and `$inc listens`. It is written even when the item is no longer on the
playlist, because it was still heard.

- **History starts at this change.** `V070CreateListeningHistory` backfilled from the playlist,
  so at most 30 days back, and from `listenedAt`, which is the latest listen the playlist saw: a
  backfilled first listen can be late, never early. `$min` means neither the backfill nor a
  re-run can move a first listen later.
- **Weeks before the first recorded listen are unknown, not zero.** The report carries
  `listeningSince`, and the chart draws no listened bar (and the tooltip says "Not recorded")
  for a week that ended before it.
- **Each article counts once, in the week of its first listen.** Posts are counted apart
  (`postsListened`), because a post is not one of the articles the other two bars count.
- **Backed up and restored** (`ListeningHistoryBackupCoverageTest`), never cleared by Clear
  content, and its index is re-created after a restore.

## Endpoint latency

`LatencyFilter` times every request, ahead of the security chain so authentication is part of
the time, and reads the route template Spring MVC matched (`BEST_MATCHING_PATTERN_ATTRIBUTE`).
`LatencyRecorder` buckets the timings in memory on fixed, roughly logarithmic bounds from 1ms to
120s (`LatencyStats.BOUNDS_MS`) and adds them to `latency_hours` with `$inc` every five minutes
and on shutdown. One document per route per UTC hour, 30-day TTL (`V071`), not backed up. The
report merges the hours' histograms and interpolates p50/p95/p99 inside the bucket each lands in,
so a percentile is accurate to its bucket, about 25%.

- **Why not Micrometer's `http.server.requests`.** Nothing scrapes it, its counters reset on every
  deploy, and per-hour percentiles would mean differencing cumulative histograms whose windowing
  depends on the registry behind it. The filter is a few lines with no such assumption and adds
  no buckets to `/actuator/prometheus`.
- **Not counted:** requests no route matched (scanners, 404s: their raw path is unbounded),
  `/actuator`, `/error` and `/ws` (the chat socket is held open for minutes; chat latency is in
  Langfuse). An asynchronous request is counted when it completes.
- **Model-backed routes are listed apart** (`dashboard.latency.model-backed`, `METHOD /template`),
  so a 30-second summary does not rank as the slowest endpoint on the site and bury a real
  regression. `AdminDashboardControllerTest` fails if an entry stops matching a real route: add
  new model-calling endpoints there.
- **Trend** compares the last 24 hours' p95 with the rest of the window. It needs 20 requests on
  each side and a move of at least 50ms and 30%, or it reads Steady (or "—" with too few).
- `DASHBOARD_LATENCY_ENABLED` defaults to `true` everywhere but the test profile.
  `LatencyEndToEndTest` switches it on in a real context and checks a real request is stored
  under its template.

## Article themes

`ArticleThemeSweep` tags every article that has a finished summary with one or two themes
from the fixed list in `dashboard.themes.themes` (`application.yml`). Every ten minutes, at most
20 articles, newest summary first, using `gpt-6-luna` with structured output and no tools (about
$0.0001 an article). The model reads the title, the source and the first 2,500 characters of the
summary. Tags are stored in `article_themes`, keyed by article id.

- **Editing the list re-tags.** Each tag records the list's version, a hash of every key and
  description, and the sweep picks up anything tagged under another version. Until it has, the
  panel still counts an old tag's keys that are on the new list, so the panel doesn't go blank.
  Keep `other`: an answer with nothing usable on the list is stored as `other`, so the article
  is settled rather than asked about again. `AdminDashboardControllerTest` checks the shipped
  list has `other` and unique lower-case keys.
- **The summary is untrusted** (a model's account of a page anyone can publish). The prompt marks
  it as data, the answer can only be a list of strings, and only keys on the list are kept, so the
  worst a hostile page can do is mis-tag itself.
- **Failures:** an article whose call fails is retried on later runs, up to 3 times under the
  same list, then left until the list changes. Three failures in a row end a run, because that
  is the model or the key, not the articles.
- **A sweep, not a change unit**, because a change unit must not call a model; and not backed up,
  because the sweep re-derives anything missing.
- `DASHBOARD_THEMES_ENABLED` is `false` in `application.yml` and `true` in production compose, so
  no test or laptop spends on the model.

The panel ranks themes for the articles listened to (by `lastListenedAt`) or summarised in the
last 30 days, with a toggle. An article with two themes counts under both, so each bar reads "how
many of the articles". The top three publishers per theme are shown under each bar, and the note
says how many articles have no theme yet.

## Vulnerabilities

The backend reads Dependency-Track with the same `DEPENDENCYTRACK_API_KEY` software-factory's
CVE scan uses. The backend loads the whole `.env`, so the key needs no compose change; compose
sets only `DASHBOARD_DEPENDENCYTRACK_BASE_URL` to the API server on the compose network. Two
requests per view: `/api/v1/project?excludeInactive=true` (each project's current metrics are
inline) and `/api/v1/metrics/portfolio/90/days` (the latest row of each day is kept).

A failure is shown on the panel, never thrown: "not configured" when there is no key, and
"answered 401" (or whatever status came back) when there is one Dependency-Track refuses. A 401
here means the CVE scan's key is wrong too. On 26 November 2026 the shared env file's
`DEPENDENCYTRACK_API_KEY` was identical to `DEPENDENCYTRACK_KEK` and got a 401, so the panel will
not work locally until that line holds a real key.

Image projects include about 40 phantom Go pseudo-version findings (a Dependency-Track analyzer
bug; see `docs/runbooks/dependency-track.md`), so their high counts read higher than the truth.
