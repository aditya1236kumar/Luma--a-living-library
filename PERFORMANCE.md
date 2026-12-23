# Luma performance report

Measured locally on 20 December 2026. The strongest repeatable improvement was browsing a deep library page. With 1,200 saved works, the p95 of page 10 fell from 538 to 89 ms in the first comparison and from 573 to 149 ms in the repeat. The signed-in home fixture made one library request instead of thirteen. No Redis instance was added.

## Current build check

The Phase 14 Vite production build produced an entry script of 328,651 bytes, or 103,726 bytes using Node’s default gzip settings. This measures only the entry JavaScript. CSS, fonts, images and lazy route chunks transfer separately. It is independent of the historical HTTP comparisons below. To repeat from the repository root after `npm.cmd --prefix frontend ci`, use PowerShell.

```powershell
npm.cmd --prefix frontend run build
node -e "const fs=require('node:fs'), dir='frontend/dist/assets/'; for(const f of fs.readdirSync(dir).filter(f=>/^index-.*[.]js$/.test(f))){const b=fs.readFileSync(dir+f); console.log(f,b.length,require('node:zlib').gzipSync(b).length)}"
```

## Environment and scope

- Windows 10 Home N build 19045, Intel Core i3-4005U at 1.70 GHz, four logical processors, 7.91 GiB physical RAM visible to Node. The benchmark client, API, mock and database share the machine. This was a working development laptop, with other local services present.
- Eclipse Temurin Java 25.0.5.1, Spring Boot 4.1.4, Maven wrapper, forked test JVM limited to 320 MiB heap and two active processors. Native PostgreSQL 17 on loopback port 55433 with pgvector and pg_stat_statements. Node 26.15.0, production Vite output, headless Chrome. No Docker benchmark was run.
- Each API run used an isolated synthetic reader with two roles, 1,200 finished works, 1,200 ratings, 1,200 tags and 1,200 time intervals. No real reading data or secrets appear in results. The generated works do not model a dense library with many authors, editions, shelves or reviews. Scheduled workers were disabled in the load test. AI was off. The external catalog was a local HTTP stub and login used a generated, verified account with an actual session cookie.
- The [Java driver](backend/src/test/java/com/luma/PerformanceTest.java) issues real HTTP/1.1 requests against embedded Tomcat. Four closed-loop workers share one private session. Each private scenario warms up with 12 requests, then measures 80. The public catalog uses one anonymous worker, four warm-ups on a separate key, then 40 queries cycling among four keys. The mock returns a single known work. Each run measures 360 requests after warm-up. The catalog client uses the identified-client rate interval. There is no external network in either benchmark.
- Values are **before → after**. Latency includes HTTP and body transfer. p95 uses nearest rank. Throughput divides request count by scenario wall time including validation, thread setup and teardown. SQL values are deltas of top-level SELECT, WITH, INSERT, UPDATE and DELETE statistics for the disposable database, excluding the statistics query. They exclude transaction control and pool commands. Execution time is cumulative PostgreSQL server time divided by measured requests. It can overlap between concurrent clients.
- A workstation pause separated the initial measurements. Both builds were measured again consecutively. Keep both comparisons because this is a short, noisy local test. Neither pair establishes capacity, load limits or production SLOs.

### First comparison

| Endpoint | Mean ms | p95 ms | Requests/s | SQL calls/request | SQL ms/request |
| --- | ---: | ---: | ---: | ---: | ---: |
| Profile | 26.47 → 21.23 | 42.01 → 19.23 | 70.69 → 123.21 | 2.00 → 1.00 | 0.14 → 0.13 |
| Library page 0 | 74.98 → 66.10 | 104.98 → 103.62 | 42.32 → 46.80 | 3.00 → 2.00 | 23.10 → 23.03 |
| Library page 10 | 372.02 → 57.28 | 537.92 → 88.70 | 10.62 → 53.18 | 3.00 → 2.00 | 352.52 → 24.52 |
| Analytics | 86.80 → 85.97 | 166.38 → 152.94 | 43.28 → 43.96 | 10.00 → 9.00 | 25.22 → 26.51 |
| Catalog | 31.83 → 34.55 | 330.19 → 327.92 | 31.35 → 28.81 | 0.00 → 0.00 | 0.00 → 0.00 |

### Repeat comparison

| Endpoint | Mean ms | p95 ms | Requests/s | SQL calls/request | SQL ms/request |
| --- | ---: | ---: | ---: | ---: | ---: |
| Profile | 61.52 → 21.10 | 133.68 → 41.07 | 63.51 → 62.77 | 2.00 → 1.00 | 0.15 → 0.14 |
| Library page 0 | 78.34 → 76.97 | 110.04 → 132.07 | 43.87 → 39.72 | 3.00 → 2.00 | 23.20 → 25.37 |
| Library page 10 | 387.26 → 100.32 | 572.71 → 149.40 | 10.08 → 36.17 | 3.00 → 2.00 | 368.47 → 49.53 |
| Analytics | 99.25 → 86.70 | 163.75 → 169.40 | 39.59 → 39.50 | 10.00 → 9.00 | 27.13 → 28.01 |
| Catalog | 33.26 → 34.50 | 327.72 → 328.83 | 29.97 → 27.74 | 0.00 → 0.00 | 0.00 → 0.00 |

**Errors and cache hits.** All four runs completed with zero measured errors, 0/360 per run and 0/1,440 combined. The driver counts timeouts, non-200 responses and missing expected fixture content. Catalog responses reported 36 hits out of 40 (90%) in each run, confirmed by four mock calls per run. Private paths have no response cache. The 90% applies only to this intentionally repetitive workload.

**Tradeoffs.** Page 10 throughput improved by about 5.0× and 3.6×. On the second comparison page 0 p95 increased from 110 to 132 ms, and analytics p95 increased from 164 to 169 ms. Mean public search latency rose in both comparisons with similar p95. The catalog miss interval, short warm-up, GC, JIT and other activity limit attribution. A few slow outliers can put a mean above its p95. There is no basis to claim a uniform speedup.

**Memory and database connections.** Maximum sampled JVM heap use was 113.07 → 113.18 MiB, then 113.56 → 113.66 MiB. The driver samples at response completion and shares the JVM with the mock and test client. These observations cannot establish peak RSS, retained heap or leak freedom. Sampled active pool connections reached three in every run. There was no measured reason to raise the pool ceiling. Sampling after requests can miss short spikes.

Raw results are available for the [initial baseline](infrastructure/performance/api-before.json), [initial optimized run](infrastructure/performance/api-after.json), [repeat baseline](infrastructure/performance/api-before-repeat.json) and [repeat optimized run](infrastructure/performance/api-after-repeat.json).

## Browser observations

Medians of five independent guest contexts per build. The library request column comes from a separate signed-in context with 1,200 synthetic provider-only records and no matching local editions. JavaScript bytes are the actual gzip body lengths from the static harness. The mobile layout was checked separately.

| Run | Chrome | JS bytes | FCP ms | LCP ms | CLS | Longest interaction event ms | Library requests |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [Initial baseline](infrastructure/performance/browser-before.json) | 159.0.8154.59 | 126,883 | 648 | 1,064 | 0.000537 | 40 | 13 |
| [Initial optimized](infrastructure/performance/browser-after.json) | 159.0.8154.108 | 103,659 | 808 | 904 | 0.000537 | 32 | 1 |
| [Repeat baseline](infrastructure/performance/browser-before-repeat.json) | 159.0.8154.108 | 126,883 | 552 | 748 | 0.000537 | 40 | 13 |
| [Repeat optimized](infrastructure/performance/browser-after-repeat.json) | 159.0.8154.108 | 103,659 | 672 | 692 | 0.000537 | 40 | 1 |
| [Final baseline](infrastructure/performance/browser-before-final.json) | 159.0.8154.108 | 126,883 | 576 | 908 | 0.000537 | 40 | 13 |
| [Final optimized](infrastructure/performance/browser-after-final.json) | 159.0.8154.108 | 103,692 | 696 | 696 | 0.000537 | 40 | 1 |

Chrome updated during the pause. The repeat and final comparisons used the same browser version. The final pair includes a frontend correction to handle mixed-case routes and trailing slashes when choosing which library records to load. Initial JS dropped **18.3%**. Median LCP improved 56 ms in the repeat and 212 ms in the final pair. FCP regressed 120 ms in both. Layout shift and the interaction proxy were flat. Earlier hero fetch priority is a potential contributor to competing early loads. The test does not isolate causality. Record field INP and repeat under representative network and device limits before setting thresholds.

## Audit and decisions

### Database and API

- **Deep pages.** The original library query looked up editions, credits and related data for rows later discarded by OFFSET. PostgreSQL now materializes the filtered page of progress records first. It enriches only that page. The same numbered API is measured on each build. For sequential traversal the browser also passes the last returned `cursor` as `after`. Shelf, tag, title, author and ISBN filters apply before pagination. A cursor is a position, never an authorization token.
- **Query count.** The access check loaded the user and grants separately. The new single projection fetches the identity, session epoch and current roles in one statement. This preserves revocation on the next request. Varying the offset did not change query count. The expensive library work was repeated processing *inside* one statement. The measurements show no application-level N+1 on these paths. Analytics still issues eight bounded aggregate queries in addition to authentication.
- **Indexes.** Existing indexes cover `reading_progress(user_id,id)`, the per-owner rating and review keys, and the work, shelf and tag relationships. The document and embedding claim queues already have partial indexes. No additional index was justified on this fixture. Substring searches using `strpos` remain a possible scan. Profile large filtered libraries and check plans with representative data before adding a trigram index.
- **Pooling.** Keep the 10-connection per-process ceiling and reduce the idle floor to two. Acquisition waits up to three seconds, validation 1.5 seconds, JDBC template statements default to 15 seconds, and PostgreSQL socket reads to 60 seconds. Pool size and statement timeout are configurable in [the environment example](.env.example). Database timeouts or acquisition failures return 503 with a retry hint when handled by the API advice. These limits cover different stages of a request and do not impose one total deadline on all endpoints.
- **Catalog.** The deterministic upstream sleeps 40 ms. The provider client spaces identified calls by 334 ms, retains bounded retries and timeouts, and now limits receipt to 4 MB. The pacing dominates the measured miss tail. High cache reuse on the four-key workload and a single app instance give no evidence for adding Redis. Test multi-instance miss duplication before considering it.
- **Caching.** Caffeine stores public searches (256), details (512) and known works (1,500) with `CATALOG_CACHE_TTL`, default 20 minutes after write. The full query or edition selection is the key. Partial details are evicted, failed loads are not inserted, and concurrent identical loads are coalesced. Changes at the provider can remain unseen until expiry or restart. No cross-request cache stores reader profiles, private analytics, documents or AI answers. TanStack Query includes the reader ID and library scope, discards unused library pages, refreshes mutations and removes private entries on session changes. The browser’s public discovery freshness window is one minute.
- **AI and background pressure.** A second simultaneous question from one reader gets rejected before model calls or quota reservation. Four active answers per process are permitted. A controlled model test verifies reentry rejection and recovery from failure. Sequential follow-ups still run retrieval because evidence and authorization can change. Model retries remain disabled and provider deadlines remain configurable. The indexing worker processes one chunk per poll, and ingestion runs one document at a time per worker. Separate PostgreSQL transaction locks serialize admissions, never model inference. Limit uploads and retries to eight pending per owner and 128 globally, and active indexing to 256 jobs per model including quota-paused jobs. Remaining ready documents wait for a later scan. No deletion task is discarded to enforce these limits. Monitor backlogs, especially when quotas pause indexing. OCR, inference speed, S3 delays and sustained worker throughput were not load tested.
- **Observability.** `/actuator/health/liveness` and `/actuator/health/readiness` remain public with hidden details. Readiness includes PostgreSQL. Administrative sessions can read `/actuator/metrics`, including `http.server.requests`, `jvm.memory.used`, Hikari metrics and `cache.gets` with cache and result tags. `luma.catalog.rejected` appears on rejection. No reader, title or prompt is used as a custom metric tag. Catalog traffic is limited to 120 requests per direct peer per minute per process, including cache hits. Override with `-Dluma.catalog.requests-per-minute=N`. The counter table is bounded and excess requests return 429. Shared reverse proxies need an edge policy to distinguish readers safely.

### Browser

The home page gives the current theme’s hero high priority and preloads the first row of covers at normal priority while the catalog loads. Vite takes the first six ISBNs from `public/catalog.json` at build time. Rebuild after reordering that file. The CSS column count determines how many covers to preload on entry. Explore and Collection load the first row eagerly once their results arrive. Other rows use native lazy loading, so browsers can still request nearby images before scrolling.

The [cover tests](frontend/e2e/covers.spec.ts) hold the catalog response and check that the browser requests just the expected covers early and reuses them when the shelf renders. This measures request order and reuse. Time saved depends on the connection, cache and browser.

Route components, the shelf dialog and the chart code load on demand. Failed route loads offer a reload. Catalog suggestions wait 400 ms, skip ineligible queries and abort superseded requests. Standard API and public discovery fetches have 30-second browser deadlines. Upload and streamed research use longer limits. Check the latest server state before retrying a timed-out write.

The reader provider memoizes normalized books, avoids full library loads on routes without book controls and requests edition-backed records on the curated routes. The signed-in fixture contains only provider works without local ISBNs. The new filter returns an empty edition set in that case. Dashboard previews render at most 12 in-progress books. The library still renders 24 books per page and defers input-driven filtering over precomputed searchable text. Full-library views and recommendations still collect all pages in memory. Benchmark larger real histories before replacing this approach with server-filtered views.


## Reproduce

Use the historical Phase 11 snapshot for both sides. Later frontend formatting and AI configuration changes prevent the [comparison patch](infrastructure/performance/phase11.patch) from applying cleanly to the current application. From a clone with that revision available, create two disposable worktrees in unused sibling directories.

```powershell
git worktree add --detach ../luma-perf-after d8210f0
git worktree add --detach ../luma-perf-before d8210f0
Set-Location ../luma-perf-before
git apply --reverse --check infrastructure/performance/phase11.patch
git apply --reverse infrastructure/performance/phase11.patch
```

The reversed patch reconstructs the earlier runtime while preserving the measurement harness in both copies. Run the following checks from each worktree root separately with identical hardware, fixtures and configuration. Stop if the revision or patch check is unavailable. Keep new measurements separate from the [recorded JSON](infrastructure/performance). A run against today’s checkout is a new comparison.

### API benchmark

Use the [Java HTTP load test](backend/src/test/java/com/luma/PerformanceTest.java) from both copies with Java 25. It exercises the full local HTTP stack. Do not run against a shared or production cluster. It creates a statistics extension, runs ANALYZE and creates then deletes a randomly named test reader and catalog rows. Its SQL counts are database-wide. Disable other clients on the disposable database. The fixture has a randomly generated password and does not send mail. No real Open Library requests, LLM calls or customer activity enter the test.

The original runs used the [native test option](DATABASE.md) on port 55433 with PostgreSQL 17, pgvector and `shared_preload_libraries=pg_stat_statements` set **at server startup**. Use a fresh cluster and a role with extension permissions. These equivalent PowerShell commands create a disposable container for the same protocol. The Docker alternative has not been run on this machine.

```powershell
$env:DB_USER = 'postgres'
$env:DB_PASSWORD = node -p "require('node:crypto').randomBytes(24).toString('hex')"
$env:POSTGRES_PASSWORD = $env:DB_PASSWORD
docker run --name luma-perf --rm -d -p 127.0.0.1:55433:5432 -e POSTGRES_PASSWORD pgvector/pgvector:0.8.7-pg17-bookworm postgres -c shared_preload_libraries=pg_stat_statements
docker exec luma-perf pg_isready -U postgres
```

After the database is ready, run in each copy, one at a time, using the same database. The explicit local port makes the test harness use the disposable `postgres` database. Do not configure production secrets in either copy.

```powershell
Set-Location backend
.\mvnw.cmd -B "-Dluma.test.localPort=55433" "-Dluma.benchmark=true" "-Dtest=PerformanceTest" "-DargLine=-Xmx320m -XX:ActiveProcessorCount=2" test
Get-Content target/performance.json
Set-Location ..
```

Stop only the disposable benchmark container when finished.

```powershell
docker stop luma-perf
Remove-Item Env:POSTGRES_PASSWORD,Env:DB_PASSWORD,Env:DB_USER
```

### Browser benchmark

Use Chrome, Node 26 and the locked frontend dependencies. Install the pinned Playwright driver in the ignored helper directory. The [runner](infrastructure/performance/browser.cjs) hosts built files on a temporary loopback port, stubs account and library responses, blocks off-origin requests and uses a new browser context for each run. No API server is required.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run build
npm.cmd install --prefix .local --no-save --ignore-scripts playwright-core@1.66.1
node infrastructure/performance/browser.cjs frontend/dist .local/browser-results.json
```

Retain the output before switching builds. Run both on the same browser version and idle hardware. Five guest navigations and a separate signed-in navigation simulate a desktop viewport of 1366 × 768 with no network or CPU throttling. The script clicks the search input, types Dune, then presses Escape. It records the largest interaction event duration visible to the Event Timing observer. Values below the 16 ms reporting threshold may be absent. This short interaction sample cannot establish field INP. CLS uses the maximum session window. Field Core Web Vitals at the 75th percentile require real-user telemetry.
