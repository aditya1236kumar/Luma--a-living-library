# Luma development progress

## Current status

**Phase 14 — Portfolio review and documentation, 21 December 2026.**
Search is public. Guests save locally and verified readers save to PostgreSQL.
Opt-in models can index extracted passages and answer questions with page citations. Hosting cutover remains deferred.
[Engineering standards](AGENTS.md) govern each explicitly requested phase.

| Phase | Scope | Status |
| --- | --- | --- |
| 0 | Repository audit, architecture and migration plan | Complete |
| 1 | Reproducible foundation | Implemented, local checks passed |
| 2 | Digital library interface | Implemented, frontend checks passed |
| 3 | Database and persistence | Implemented, native PostgreSQL tests passed, Docker run pending |
| 4 | Authentication and authorization | Implemented, live provider checks pending |
| 5 | Open Library discovery | Implemented and checked locally |
| 6 | Personal library management | Implemented and checked locally |
| 7 | Document management and ingestion | Implemented and checked locally |
| 8 | Document-grounded research | Implemented and checked locally |
| 9 | Explainable personal recommendations | Implemented and checked locally |
| 10 | Personal reading analytics | Implemented and checked locally |
| 11 | Performance and reliability | Implemented and benchmarked locally |
| 12 | Quality assurance | Local tests and coverage complete, hosted CI pending |
| 13 | Deployment preparation | Native verification, container verification pending |
| 14 | Portfolio review and documentation | Reviewed locally, deployment gates remain open |
| Deferred | Production readiness and hosting cutover | Proposed |

## Homepage loading fix, 23 December 2026

The local Vite server served a bare `__HOME_ISBNS__` reference. React threw a
ReferenceError and the route boundary displayed “This page couldn’t load”.
Vite now supplies the optional list through `import.meta.env.HOME_ISBNS`.
Home ignores missing or invalid hints and still renders search and the catalog.

The new homepage test reproduced the crash without preload hints and passed
after the fix. All 50 frontend tests, lint, formatting and the build passed.
Three Chrome tests verified production cover preloading. Local guest checks
covered 18 URLs, a dark-theme refresh and returning Home from Explore.
The repository scan covered 327 tracked files for related references and
integrity checks. Signed-in workflows and the full Java suite were not rerun.

## First-row cover loading, 23 December 2026

Home preloads two to six curated covers while the catalog loads. Explore and
Collection request the first row eagerly once results arrive. Later rows remain
lazy. See [browser performance](PERFORMANCE.md#browser) for the loading policy.

The production frontend build, lint, changed-file formatting and all 49 frontend
unit tests passed. Three Playwright tests in Chrome verified early requests and
reuse at 390, 820 and 1440 pixels. A local Classics search also showed six eager
and six lazy covers on desktop through Next and Previous. Live search still
depends on Open Library. Real-world load times have not been benchmarked.

## Explore pagination fix, 23 December 2026

Explore now shows the current result range using the API page number, page size
and number of books returned. The label preserves estimated and unavailable totals.
The frontend build, lint, formatting for both changed TypeScript files and six
discovery tests passed. Chrome confirmed that Next and Previous moved the Classics
range from 1–12 to 13–24 and back. Short, single-result and empty pages were
checked in unit tests only. The existing 100-page search limit still applies.

## Phase 14 record

- Reconciled [README](README.md), [architecture](ARCHITECTURE.md), [schema](DATABASE.md), [testing](TESTING.md), [performance](PERFORMANCE.md), [deployment](DEPLOYMENT.md) and the [roadmap](ROADMAP.md) with the implementation. Added [contribution](CONTRIBUTING.md) and [security](SECURITY.md) guides and consolidated the model report in [AI-EVALUATION.md](AI-EVALUATION.md). Corrected stale setup, design and research references.
- Captured four [screenshots](docs/screenshots) from a local production frontend build. Entered sample progress through guest controls. [The audit](AUDIT.md) records the generic tab title on some lazy-loaded pages, limited evaluation data and pending deployment gates. Retained dependencies used by the two independent application paths.
- Restored the existing Phase 12 and 13 changes from the isolated release worktree after the Java migration run stopped. Kept its validation history below. Compared the current Java sources, tests, POM and dependency tree with the previously verified build. This phase introduced no new application behavior.
- Verified the proxy health response, Swagger UI, 49 OpenAPI operations across 37 paths and a native PostgreSQL schema with 13 migrations, 33 application tables and 39 foreign keys. Compared the relationships and local Markdown references with repository files. Recomputed local benchmark and model summary values from saved JSON. Checked the historical performance patch against the Phase 11 revision.
- Updated Unix instructions and CI to invoke the tracked non-executable wrapper through `sh ./mvnw`. The container build sets its own executable permission and installs `unzip`. The shell syntax passed locally. Git Bash lacked `unzip` and the wrapper rejected the fallback tar archive against the ZIP checksum. The documented Windows wrapper passed. Linux CI execution remains pending.
- Reran Prettier, ESLint, 47 Vitest tests, the strict production frontend build, Java formatting and 17 standalone Java tests. Checked shell syntax and deployment configuration structure. The previous full backend run had 70 passes. The six-query model evaluation also comes from an earlier phase. No full database suite, live inference, provider integration, Docker launch or hosted CI rerun in this review.
- Run via [local setup](README.md#start-luma-20-locally). Public hosting, external publication and paid provisioning remain outside this review.

## Phase 13 record

- Added multi-stage Dockerfiles, allowlisted build contexts, Caddy routing, the local Compose app profile, a separate production stack, database bootstrap, secret templates, encrypted backup and CI release checks. Production uses one origin for cookies and CSRF and a non-superuser role for migrations.
- Updated the workflow, profiles, AI reservations, migration tests and operator guides. V13 stores aggregate UTC-day reservations to enforce service-wide limits across readers and API processes. Paid AI defaults off. Legacy Netlify configuration remains unchanged.
- [Deployment and recovery](DEPLOYMENT.md) includes startup, provider costs, limits, HTTPS, maintenance and rollback. Use the local app profile for rehearsal. No paid infrastructure or external release was created.
- Maven built the JAR. On an isolated native PostgreSQL 17 cluster with pgvector, 70 backend tests passed and three opt-in suites were skipped. All 13 migrations validated. Compose validated both configurations. Caddy validated both profiles. The local container startup attempt failed because no Docker Engine was available. Image scans, hosted CI, an actual restore and live providers remain unverified.
- Clean frontend production build, ESLint, Prettier and all 47 Vitest tests passed. The Windows checkout introduced CRLF formatting failures, so .gitattributes now keeps frontend text files on LF. A native rehearsal with Caddy and the packaged Spring prod profile verified TLS, HSTS, the HTTP redirect, deep links, secure session cookies, readiness, restricted CORS and blocked public Actuator access. See the [local evidence](DEPLOYMENT.md#local-release-evidence) for limitations.

## Phase 12 record

- Added [MockMvc error and catalog contracts](backend/src/test/java/com/luma/books/discovery/CatalogControllerTest.java), [reading progress rules](backend/src/test/java/com/luma/library/LibraryUpdateTest.java) and the [Spring browser harness](backend/src/test/java/com/luma/ai/BrowserJourneyTest.java). Maven now supports JaCoCo coverage, Spotless and a standalone JUnit 5 profile. The Spring integration suite uses the Boot-managed JUnit 6 engine because its extension calls a method missing from 5.14.2.
- Added React Testing Library checks for search, private session state and evidence display. Added [Playwright journeys](frontend/e2e/reader.spec.ts), axe scans, strict test compilation and V8 coverage. Updated the frontend lockfile, CI workflow, README, roadmap and [test guide](TESTING.md).
- Fixed skipped heading levels in catalog and curated grids and a sign-out race that redirected to login. Verified the home redirect after logout, a blocked private route, account deletion, saved progress, retrieval, citation details and conversation cleanup.

### Phase 12 checks

- Native PostgreSQL 17 with pgvector passed all 12 migration validations and 69 regular backend tests. The 17 standalone JUnit 5 checks overlap the regular suite. Two Playwright tests passed in the separate opt-in browser run. The catalog, mail and AI providers were replaced with deterministic fixtures.
- All 47 frontend tests, strict production build, lint, formatting, npm audit and dependency tree comparison passed. Spotless checked whitespace in 134 Java files and full formatting in three new tests. JaCoCo recorded 80.9% lines and 66.3% branches. Vitest recorded 26.3% lines and 23.8% branches without Playwright.
- Use [local setup](README.md#start-luma-20-locally) to run the application and [TESTING.md](TESTING.md) to reproduce checks in isolation. Remaining work includes broader rendered page tests, manual accessibility review, Java dependency vulnerability scanning, cross-browser validation and a hosted Docker/Testcontainers run. Live AI evaluation and performance benchmarks remain separate opt-ins.

## Phase 11 record

- Updated the library query to select a page before joining metadata. Added cursor traversal and edition filtering. Session checks now read roles and the session epoch together on every private request.
- Added catalog rate limits, cache metrics, bounded document and AI work, database timeouts and overload handling. Kept the existing per-process public cache. The controlled workload did not justify Redis.
- Split frontend routes and the shelf dialog, prioritized the home image, scoped library requests, deferred filtering and bounded dashboard previews. Added browser request deadlines and recovery for failed page loads.
- Added [PERFORMANCE.md](PERFORMANCE.md), the [HTTP driver](backend/src/test/java/com/luma/PerformanceTest.java), [browser driver, raw results and comparison patch](infrastructure/performance). Updated setup, environment, architecture, roadmap, library and discovery documentation. Use the [local startup guide](README.md#start-luma-20-locally) for the app and [isolated benchmark instructions](PERFORMANCE.md#reproduce) to repeat the measurements.

### Phase 11 checks

- Native PostgreSQL verification passed 55 backend tests. The regular suite skipped the opt-in performance and live AI runs. The performance test ran separately four times with 0 errors in 1,440 measured requests. Frontend build, lint, formatting and 36 tests passed, including library loading on mixed-case routes with trailing slashes. Signed-in browser checks passed on desktop and mobile layouts, including journal updates and dashboard totals.
- With 1,200 synthetic works, repeat page 10 p95 fell from 573 to 149 ms and SQL calls per library request fell from three to two. The browser fixture transferred 18.3% less initial gzip JavaScript and made one library request instead of 13. Public catalog hits were 90% with four repeated keys.
- Repeat first paint with content was 120 ms slower. Page 0 and analytics p95 rose, and mean catalog latency rose slightly. These short local runs do not establish production capacity, real provider latency or field Core Web Vitals. Docker and live AI evaluation were not rerun.

## Phase 10 record

- Added [Flyway V12](backend/src/main/resources/db/migration/V12__reading_analytics.sql), [calendar, analytics queries and goals API](backend/src/main/java/com/luma/analytics) and shared time zone validation. Updated library date checks, session DTOs, journal storage and the reading session entity. Existing sessions have no page count unless a reader adds one.
- Added [dashboard components, Chart.js charts and frontend tests](frontend/src/features/analytics), responsive styles and journal page entry. Updated the frontend dependency lock, reader cache refresh, database guide, architecture, roadmap, library guide and README.
- Run the [normal application setup](README.md#start-luma-20-locally), including `npm.cmd --prefix frontend ci` after pulling the updated lockfile. Sign in and open [Reading dashboard](http://localhost:5173/dashboard). See [measurement rules and API](docs/analytics.md) for local date handling, streaks, goals and achievement calculation.
- Page totals include explicit session counts only. Overlapping intervals count once for reading time. Undated completions count toward lifetime books and completion achievements but have no date for streaks, charts or annual challenges. Favorite lists depend on available metadata. Derived achievements can change when the underlying activity is corrected or removed.

### Phase 10 checks

- Maven clean verification on isolated PostgreSQL 17 with pgvector passed 51 tests. One optional live AI evaluation was skipped. [Analytics tests](backend/src/test/java/com/luma/analytics/AnalyticsTest.java) cover overlap, streaks, leap day, DST, midnight, annual rollover, corrections, duplicate prevention and isolation. HTTP checks cover validation and authentication.
- Frontend build, lint, formatting and 33 tests passed. The packaged API started with V12. Chrome verified a temporary reader’s empty state, three saved targets, session logging, totals, goals, chart switching, keyboard heatmap navigation, monthly table and a single award after reload at 390 and 1320 pixel widths. Deleted the test account. Docker and production-scale performance remain unverified.

## Phase 9 record

- Added [V11](backend/src/main/resources/db/migration/V11__recommendation_preferences.sql), [private preferences and dismissals](backend/src/main/java/com/luma/recommendations), and subject and author metadata in discovery, import and library reads. Adjusted the development seed to reuse an existing science fiction category.
- Added the [recommendation page](frontend/src/pages/RecommendationsPage.tsx), [ranking code and tests](frontend/src/features/recommendations), navigation, reader metadata and responsive styles. Updated the architecture, database guide, discovery guide, README and roadmap.
- After [normal startup](README.md#start-luma-20-locally), sign in and open [Recommendations](http://localhost:5173/recommendations). No additional dependencies, API keys or model server are required. Open Library expansion is optional.
- [Evaluation and limitations](docs/recommendations.md) cover eight synthetic profiles. Macro Precision@3 was 0.4167, Recall@3 was 0.8125 and nDCG@3 was 0.7984. The genre baseline scored 0.3333, 0.5625 and 0.5484. These small editorial tests cannot predict reader satisfaction. Sparse subjects and translation aliases limit matches. Collaborative filtering awaits genuine interaction data.

### Phase 9 checks

- Clean Maven verification passed on isolated PostgreSQL 17 with pgvector. 45 tests passed and the opt-in Phase 8 model evaluation was skipped. The frontend build, lint, formatting and 31 tests passed.
- Chrome checked 390 and 1320 pixel layouts, all five sections, live Open Library author expansion and a simulated 503 response. Verified preference updates, persistent dismissal, exclusion of a completed title, reset with library preservation and temporary account cleanup. The packaged API started with V11 and the existing local AI settings. Docker and production load were not tested.

## Phase 8 record

- Added [V10](backend/src/main/resources/db/migration/V10__grounded_research.sql) and [the research feature](backend/src/main/java/com/luma/ai). Spring AI supports independently configured OpenAI-compatible chat and embedding endpoints. PostgreSQL stores usage, model-specific jobs, vectors, private conversations, messages and passage references.
- Added [the chat page](frontend/src/pages/WorkspacePages.tsx), [streaming client and source dialog](frontend/src/features/ai), source selection, study tools, follow-up questions and history. Document deletion also removes dependent transcripts.
- Updated page chunking, configuration, dependency lock, diagram, setup and roadmap. [Architecture and local setup](docs/research.md) describe the context budget, ranking, failure handling and authorization.
- [Measured results](AI-EVALUATION.md) include a failed attribution baseline and the improved run. The small local model frequently omitted source numbers. Short extractive responses can be matched to a unique excerpt after lexical checks. Unsupported claims are withheld. These checks cannot establish semantic truth.
- The local development set has four answerable and two unsupported cases. Recall@2 was 4/4, supported citations 4/4, grounded answers 4/4 and appropriate abstentions 2/2. Mean retrieval took 52.3 ms and mean server response time was 1815.5 ms. Prompt tuning used this set. Broader accuracy is unknown.

### Phase 8 checks

- Frontend production build, lint, formatting and 23 tests passed. Verified the local runner and both model digests. The opt-in Spring AI evaluation ran against real MiniLM and Qwen models with native PostgreSQL 17 and pgvector.
- Maven clean verification passed with 44 tests and one opt-in evaluation skipped in the regular suite. The separate live evaluation passed. Checked build inputs and the regenerated dependency lock against the repository, parsed YAML, verified 38 database diagram relationships and checked 200 documentation targets.
- Started the packaged API with V10 and both local models. Chrome verified the flow at 390 and 1320 pixels using a temporary reader. Uploaded an original TXT note, waited for indexing, received `47 [1]` and opened the matching page 1 excerpt. Reloaded the saved conversation, deleted the source and confirmed the transcript disappeared. Removed the test account and verified file cleanup.
- To run locally, follow [application setup](README.md#start-luma-20-locally) and [the CPU model instructions](docs/research.md#local-cpu-option). Sign in, upload an authorized file in [Documents](http://localhost:5173/documents) and select it in [Ask Luma](http://localhost:5173/ask) after indexing.
- Docker, hosted providers, production quotas and adversarial testing beyond the included checks remain unverified. AI stays disabled unless explicitly configured.

## Phase 7 record

- Added [Flyway V9](backend/src/main/resources/db/migration/V9__document_ingestion.sql), [document APIs, storage providers and a PostgreSQL-backed worker](backend/src/main/java/com/luma/documents). Extended database and account tests. Updated the Maven dependency lock, configuration profiles and sample environment.
- Replaced the disabled page with [the signed-in workspace](frontend/src/pages/DocumentsPage.tsx), [reusable controls](frontend/src/features/documents) and [responsive styles](frontend/src/styles/documents.css). Upload progress measures the network transfer. Extraction status comes from persisted jobs.
- Documented [ingestion, HTTP APIs, deployment settings and limits](docs/ingestion.md). The row lease permits recovery after a crash. Publication checks the lease to prevent a late worker from recreating deleted text. The deletion trigger also runs on account deletion. Database cleanup commits with a retryable file-deletion record.
- Follow the [setup guide](docs/setup.md) and open [Documents](http://localhost:5173/documents). Use only files you have permission to process.

### Phase 7 checks

- Java 25 Maven clean verification passed all 36 backend tests on isolated PostgreSQL 17 with pgvector. The generated dependency tree matched the lockfile. The model fixture is scoped to the test run and the rollback test verifies that cancelling deletion preserves the file.
- Frontend production build, lint, formatting and 20 tests passed.
- The seven focused backend tests passed, covering generated PDFs, text, storage errors, recovery, ownership, page-aware overlap, deletion races, vector cascades and S3 calls to a loopback fixture.
- Headless Chrome exercised the packaged server at mobile and desktop widths. Verified drag-and-drop TXT, plain text rendering, rename, move, filtering, duplicate rejection, direct deletion, damaged PDF feedback and valid PDF preview. Removed both temporary accounts and confirmed zero remaining upload files. The development database migrated to V9 and the proxied health check returned UP.

### Phase 7 limitations

- OCR, embedding generation and semantic retrieval are outside this phase. A PDF with no extractable text reports OCR required. Mixed PDFs expose selectable text only.
- A live production bucket, retention policies and provider permissions remain unverified. Configure storage and parser isolation before a public deployment. The local worker limits heap and runtime but shares the host service account.
- The local test environment uses an isolated native PostgreSQL cluster with pgvector. Docker and hosted Actions have not been exercised for this phase.

## Java 25 runtime upgrade

### Completed work

- Updated `backend/pom.xml` to compile for Java 25.
- Updated `.github/workflows/ci.yml` to run the hosted CI backend with Temurin 25.
- Updated active Java prerequisites and runtime labels in `README.md`, `DATABASE.md`, `AGENTS.md`, `ARCHITECTURE.md`, and `ROADMAP.md`.
- No Spring Boot, Maven, container, or application dependency upgrade was required for the runtime-only target.
- Java 25.0.5.1 and Maven Wrapper 3.9.11 were verified locally.
- Java 25 was already the committed Maven and CI target when this run began, so no additional runtime or dependency version changes were needed.

### Validation

- JDK 25.0.5.1 and Maven Wrapper Maven 3.9.11 start successfully.
- `backend/mvnw.cmd -q -Dmaven.test.skip=true clean compile` passed with Java 25 for production sources.
- `backend/mvnw.cmd clean test-compile -q` passed on JDK 25 during the current upgrade run.
- An earlier test compilation exposed a repository method mismatch; the test fixture was subsequently corrected to use `UserRepository.save`.
- Maven direct-dependency extraction and CVE validation completed; no known CVEs requiring fixes were found.
- JDK 21 baseline compilation is not supported by the current source: `OpenLibraryClient` uses `HttpResponse.BodyHandlers.limiting`, which is unavailable on JDK 21. The Java 21 baseline test suite therefore could not run.
- The current Java 25 `clean test` run discovered 73 tests: 26 passed, 44 errored while Testcontainers could not find a Docker environment, and three opt-in tests were skipped. The errors were database-container startup failures, not assertion failures.
- JaCoCo coverage was not collected because the database-backed suite could not complete.

### Remaining work

- Run the full backend suite with Docker/Testcontainers or an isolated native PostgreSQL 17 cluster with pgvector; neither database runtime was available in this environment.
- Hosted GitHub Actions execution remains environment-dependent.

### Local Java 25 execution

From the repository root in PowerShell:

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
docker compose up -d --wait db mailpit
Set-Location backend
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

On macOS or Linux, set `JAVA_HOME` to the installed JDK 25 directory, start Compose from the repository root, then use `cd backend && sh ./mvnw clean verify && sh ./mvnw spring-boot:run`.

## Phase 6 record

- Added [V8](backend/src/main/resources/db/migration/V8__personal_library.sql) and updated the [database diagram](DATABASE.md). Existing progress remains valid. Favorites, page counts, dates, tags and layout preference persist in PostgreSQL. Work bookmarks also support books without an ISBN.
- Extended the [library feature](backend/src/main/java/com/luma/library) with request DTOs, versioned writes, custom shelves, filtered queries and paginated journal APIs. Owner checks run inside transactions. The database rejects duplicate inserts even if concurrent requests both pass application validation.
- Updated [reader components](frontend/src/features/reader), catalog cards and reading pages. Added [library styles](frontend/src/styles/library.css), account-scoped optimistic updates and rollback tests. Search and counts use the data already loaded for catalog bookmarks. Large collections will benefit from server-side counts and targeted lookups.
- [Usage and API](docs/library.md) · [Local setup](docs/setup.md) · [Roadmap](ROADMAP.md)

### Phase 6 checks

- Maven Wrapper clean verification passed 29 tests on Java 21 using isolated local PostgreSQL 17 with pgvector, including migration validation, invalid progress, duplicate and stale writes, transaction rollback and cross-account access. Docker and Testcontainers were unavailable on this host. The test database was stopped after verification. The dependency tree matches the lockfile.
- React production build, TypeScript, ESLint, Prettier and 18 Vitest tests passed. Chrome used a temporary verified account at mobile and desktop widths. It created and renamed a shelf, saved a favorite with tags and a review, filtered the library, switched layout, tracked pages, verified completion, the completion date, notes, bookmarks and session history after a hard reload and deleted the test account.
- The local API on port 8081 runs the verified Java 21 build. An independent edit raised the Maven target to Java 25 after the test build was staged. See the Java 25 runtime upgrade section above for current verification and the test-compilation blocker. Use JDK 25 when rebuilding.
- Validated the updated ER diagram against 33 foreign keys and checked Markdown links and YAML. No public deployment was attempted.

## Phase 5 record

### Implementation

- Added the [discovery package](backend/src/main/java/com/luma/books/discovery/) with the `BookProvider` contract, HTTP adapter, Open Library mapping, validation, public search, suggestions, details, cache and import service. Added Caffeine to the Maven dependencies and resolved tree. Updated the Spring public GET allowlist, configuration and `.env.example`.
- Added [migration V7](backend/src/main/resources/db/migration/V7__catalog_identifiers.sql) and extended [the personal library](backend/src/main/java/com/luma/library/PersonalLibraryController.java) to save work IDs without requiring an ISBN. Guest snapshots and private account records remain separate.
- Updated [catalog components](frontend/src/features/catalog/), reader storage, routes, reading pages and styles. Added work details, related titles, explicit cache labels, filtering, paging and a dedicated local collection. Updated both legacy adapters and the original page to eliminate fixed result lists, artificial totals and unsupported statistics.
- Added [mock provider tests](backend/src/test/java/com/luma/books/discovery/OpenLibraryTest.java), extended HTTP integration and migration tests and added [frontend contract checks](frontend/src/features/catalog/discovery.test.ts). Updated the README, setup, design, architecture, database, authentication and roadmap documents.

### Engineering decisions

A work identifies a title across editions. The edition provides its ISBN, publication date and page count. A book can be saved before those details are available. Discovery fetches public metadata outside write transactions. Separate page counts and provider totals keep pagination honest. A bounded cache reduces repeated calls. Query-specific state and fetch cancellation prevent old responses from replacing the active search.

### Verification

- Java 21 Maven Wrapper clean verification passed 27 tests against isolated native PostgreSQL with pgvector. Verified the dependency tree and build inputs. The local API on port 8081 now serves the Phase 5 build. Docker and the default Testcontainers run remain unverified on this host.
- Production frontend build, ESLint, Prettier and 15 Vitest cases passed. The standalone Java source compiled and the Netlify handler passed mocked success, limit, zero, missing-total, malformed and failure checks.
- Live checks through Vite exercised title, ISBN, author, genre, language, sort, detail enrichment, a repeat cache hit and a unique no-match query. Browser checks at 390 and 1360 pixels covered work details, guest saving and reload, separate curated search, suggestions, empty results, retry, paging and delayed responses.
- Availability of covers, descriptions, editions and reading access depends on the provider. The rate limiter and cache apply to one process. A production deployment needs coordinated quotas across replicas and an identified operator contact. No public deployment was made.

### Run locally

See [the discovery guide](docs/discovery.md). Start PostgreSQL with `docker compose up -d --wait db`, run `.\mvnw.cmd spring-boot:run` from `backend` and `npm --prefix frontend run dev` from the root. Use [Explore](http://localhost:5173/explore) for public search or [Luma’s collection](http://localhost:5173/collection) for bundled titles.

Suggested commit — `feat(discovery): integrate Open Library search, work details and saved titles`

## Phase 4 record

### Implementation

- Added Spring Security, OAuth2 Client and mail starters to `backend/pom.xml` and updated `dependencies.lock`. Updated Spring profiles, the CORS allowlist, `.env.example` and Compose with a loopback-only Mailpit inbox.
- Added [account services, filters, security policy and controllers](backend/src/main/java/com/luma/auth/), updated user persistence, introduced Flyway V5–V6 and aligned the development seed. Existing READER assignments become USER. New accounts never grant themselves ADMIN.
- Added [personal reading endpoints](backend/src/main/java/com/luma/library/PersonalLibraryController.java) and owner-scoped queries for private resource summaries. The 20 bundled ISBNs now resolve to database works. Browser guests keep their existing data separately.
- Added the [React session provider and API client](frontend/src/features/auth/), account forms, protected routes and server-backed shelf updates. Updated navigation, reading views and account styles.
- Added [HTTP integration tests](backend/src/test/java/com/luma/AccountTest.java) and frontend account-client tests. Updated migration and security expectations, README, architecture, roadmap, database, setup and design documentation.

### Decisions

First-party cookies keep the session identifier inaccessible to React. Spring Security checks CSRF on writes. An authenticated request rechecks the current account, role grants and session epoch. Changing a password increments the epoch to invalidate other sessions. Account creation requires proving control of the address before choosing a password. Reset and deletion use separate single-use tokens. ADMIN access does not change resource ownership.

### Validation

- Java 21 Maven Wrapper clean verification passed 19 backend tests with native PostgreSQL 17 and pgvector on an isolated local port. The default Docker-backed Testcontainers path remains unverified on this host. The build used a separate source copy to avoid the Windows lock on the original server JAR.
- Frontend type checking and production build, formatting, lint and 11 Vitest cases passed.
- A mobile-width headless Chrome run with local Mailpit exercised the protected route, registration, verification, login, profile rename, saving a book, reloading, guest isolation, logout, password recovery, signing in again and confirmed account deletion. No external messages were sent.
- The Google authorization redirect and subject mapping were tested with development values. Real Google consent, authenticated external SMTP and deployed HTTPS settings require staging credentials and infrastructure. Sessions, throttling and the mail queue currently run in one JVM.
- Started the packaged application against the original development database. Flyway upgraded V1 to V6. The Vite proxy returned readiness `UP`, an anonymous session and a CSRF response with an HttpOnly, SameSite=Lax development cookie. The local inbox is available on port 8025.

### Run locally

Configure `.env` from `.env.example`. Run `docker compose up -d --wait db mailpit`. In `backend/` run `.\mvnw.cmd clean verify` then `.\mvnw.cmd spring-boot:run`. In another root terminal run `npm --prefix frontend ci` and `npm --prefix frontend run dev`. Follow [the account guide](docs/authentication.md) to verify email with Mailpit, configure Google and grant roles.

Suggested commit — `feat(auth): secure reader accounts and private libraries with Spring Security`

## Phase 3 record

### Implementation

- Added Flyway V2–V4 under [db/migration](backend/src/main/resources/db/migration/).
  V1 remains unchanged. Added [development fixtures](backend/dev/seed.sql)
  outside the packaged resources.
- Added 25 entities and 25 repositories in [the backend features](backend/src/main/java/com/luma/),
  shared audit and version handling, transactional `ReadingService` and
  `EmbeddingService`, and embedding settings in `application.yml` and `.env.example`.
- Updated `backend/pom.xml` and `backend/dependencies.lock` for Hibernate Vector
  and PostgreSQL Testcontainers. Added `DatabaseTest` and `DatabaseTestSupport`,
  shared the setup with `FoundationTest` and clarified the CI verification step.
- Added [DATABASE.md](DATABASE.md) with the Mermaid diagram, commands and design
  rationale. Updated the README, setup guide, architecture and roadmap.

A work has one progress record per reader even when several shelves contain it.
The database rejects invalid combinations and stale updates. A session and its
progress change commit together. Storing embeddings separately lets two model
versions reuse the same source passage while PostgreSQL checks each vector length.

### Validation and local execution

- Java 21 Maven Wrapper `clean verify` passed 15 tests (11 persistence and 4 HTTP)
  against isolated native PostgreSQL 17.12 with pgvector 0.8.7. No tests were skipped.
  The initial packaging step hit a Windows lock on the running JAR. A clean build
  in a separate copy of the backend passed and reproduced `dependencies.lock`.
- Verified clean V1–V4 migrations, a repeat migration with zero pending changes,
  and an upgrade on a separate database initialized through V1. The packaged
  service returned `UP` before and after the upgrade. Hibernate validated V4.
  Checked the diagram against all 30 foreign keys.
- Docker was unavailable. The default Testcontainers run stopped at Docker
  discovery. The native run used `-Dluma.test.localPort=55433`. The container
  startup path and GitHub Actions run still need verification on a Docker host.
- For a local run, configure `.env` per [README.md](README.md), start
  `docker compose up -d --wait db` and from `backend/` run `.\mvnw.cmd clean verify`
  then `.\mvnw.cmd spring-boot:run`. See [the database guide](DATABASE.md)
  for the explicit local test override and optional seed.

The running development database was left unchanged. Authentication, private
HTTP APIs, browser synchronization, file processing, AI providers, vector search
and historical goal reporting are outside this phase.

Suggested commit — `feat(db): add normalized Luma persistence and pgvector safeguards`

## Phase 2 record

Run `npm --prefix frontend ci` once, then `npm --prefix frontend run dev` from the root.
Open [Luma](http://localhost:5173). For the Settings health check, start the
backend and database as explained in [README.md](README.md).

| Area | Changes |
| --- | --- |
| Navigation and screens | Replaced the preview in `frontend/src/main.tsx`, `layouts/` and `pages/` with the requested ten page designs. Sign-in and registration have separate routes. |
| Shared design | Added `components/Primitives.tsx`, theme tokens in `styles.css`, responsive rules in `styles/`, illustrations in `assets/` and a favicon in `public/`. Updated the frontend npm manifest and lockfile for local fonts and Lucide icons. |
| Discovery | Added `features/catalog/`, `public/catalog.json` and 20 verified cover images in `public/covers/`. URL parameters preserve search and sorting when the reader reloads or shares the page. |
| Reading | `features/reader/` stores local shelf, progress, name and preference changes. Dashboard counts derive from the same records. This avoids separate counters drifting out of sync. The existing readiness check moved to Settings. |
| Documentation | Updated README, architecture and roadmap. The [design guide](docs/design.md) covers the component system, source data and illustration prompts. |

### Verification evidence

- Production TypeScript and Vite build, ESLint and Prettier checks passed. Eight
  Vitest cases passed, including five new tests covering curated results, covers,
  invalid catalog records, progress rules and unavailable browser storage.
- Headless Chrome checked the routes at 320, 360, 768 and 1280 CSS pixels,
  including an empty search. No document overflow was observed. Reviewed
  desktop, tablet and phone screenshots and both day and night illustrations.
- Automated axe-core scans on 12 route states in desktop light and mobile dark
  themes found no violations after fixes. This is limited to the tested states
  in Chrome. Full screen-reader and cross-browser certification was not performed.
- Exercised the skip link, keyboard dialog dismissal and focus restoration,
  carousel, search, filters, sorting, shelf edits, reload persistence, mobile
  navigation, profile edits, theme changes and reduced motion. Simulated a
  catalog 503, checked the loading and retry states and recovered all 20 books.

### Current limits

Search covers the bundled collection. Reading progress is entered manually and
saved in this browser. There is no server sync, account creation, AI answer
generation or document storage. Unavailable actions are disabled. No backend
or legacy code was changed during the UI phase.

Suggested commit — `feat: redesign Luma with responsive discovery and local reading shelves`

## Phase 1 record

The new applications live alongside both original entry points. The
[quick start](README.md) covers a fresh setup and the [operations guide](docs/setup.md)
lists environment variables, build commands, checks and troubleshooting.

| Area | Delivered |
| --- | --- |
| `frontend/` | Vite, React, TypeScript, Router, TanStack Query, Tailwind CSS, ESLint, Prettier and a responsive Luma preview with a real readiness check. npm lockfile and three Vitest cases. |
| `backend/` | Maven Wrapper 3.3.4 with Maven 3.9.11, Java 25, Spring Boot 4.1.4, Validation, Web MVC, JPA, PostgreSQL, Flyway, Actuator, springdoc 3.2.1, resolved dependency tree and HTTP integration tests. |
| Backend configuration | Development and production profiles, explicit CORS origins, ECS console logs, MVC problem details with error IDs, OpenAPI and a database-aware health endpoint. Future feature packages contain only package declarations. |
| Environment | Root Compose file pins a PostgreSQL 17 image with pgvector. Flyway enables the extension. Added `.env.example`, ignore rules and wrapper line endings. Removed IntelliJ metadata from Git tracking while retaining local files. |
| Delivery | Added the GitHub Actions workflow and `infrastructure/smoke.sh`. Replaced aspirational README instructions with working entry points and recorded remaining checks in the roadmap. |

### Verification evidence

- Node 26.15.0 installed the frontend dependencies. TypeScript and the Vite
  production build, lint, formatting and three tests passed. Headless Chrome
  at 1360 and 375 pixels showed the connected state without horizontal overflow.
  The manual check button worked at both sizes.
- Maven Wrapper `clean verify` passed all four integration tests with JDK 21.
  They exercised pgvector distance, readiness, CORS, OpenAPI, 404 and 405 handling.
  Spring ran against the same migrated database again from the packaged JAR.
  The production profile returned 200 for readiness and 404 for disabled API docs.
- Docker Engine was absent. The local test used isolated Windows PostgreSQL 17.12
  binaries with the 0.8.7 pgvector extension on loopback port 55432. Test files
  and unique credentials were kept under ignored `.local/`. The standard Compose
  configuration uses port 5432. The Compose and Actions files passed schema
  checks and the smoke script passed Bash syntax validation. Container startup
  and a hosted Actions run still need verification in a Docker environment.
- The Vite proxy on 5173 reached Spring on 8081. Stopping PostgreSQL changed
  readiness from 200 UP to 503 DOWN while liveness stayed 200 UP. Restarting
  PostgreSQL restored readiness without restarting either app. The legacy Java
  homepage remained reachable on 8080 throughout.

### Why the distinction matters

Liveness answers whether the application process is functioning. Readiness
answers whether it can serve a request with its required dependencies. Restarting
Java during a database outage would leave the outage unresolved. The separate
probes tell an operator which component to investigate.

The legacy search, fallback and templated responses still behave as recorded in
the [audit](AUDIT.md). The new shell does not expose them as new features.
Authentication, reader data, catalog migration and AI remain future work.

Suggested commit — `feat: establish the Luma monorepo with database-backed readiness`

## Phase 0 record

Reviewed local branch `main` at `1312902`, including the Java and Netlify
paths, public interface, README, IDE configuration, npm manifests and lockfile.
The standards and tracker were already present as untracked files.

| File | Change |
| --- | --- |
| [AUDIT.md](AUDIT.md) | Created. Current diagram, findings F1–F8, code references, runtime evidence and README discrepancies. |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Created. Target diagram, modules, folder layout, API and database proposals, migration and rollback. |
| [ROADMAP.md](ROADMAP.md) | Created. Priorities, dependencies, risks and acceptance criteria for each phase. |
| [DEVELOPMENT.md](DEVELOPMENT.md) | Updated this tracker while preserving the original baseline and standards setup record. |

### Checks and results

- Java 21.0.12.1 was available. The running Java server returned 200 for the
  homepage and 404 for the README's example query route. A two-item search
  returned eight books and an artificial total of 1,000.
- JShell reproduced two parser errors with synthetic input. A valid space hid
  the results and an empty author array produced the author name `key`.
- Node 26.15.0 invoked the exported Netlify handler directly. Simulated success,
  empty results, HTTP 503, timeout exception and malformed JSON covered both
  endpoints. The [evidence table](AUDIT.md#evidence-from-local-checks) records
  the outcomes. These were temporary checks with no fixtures added to the app.
- No automated suite, Maven project or npm build script exists. No production
  build, deployed Netlify test, browser accessibility pass or live upstream
  availability check was performed. No application files were changed or deleted.

### Engineering lessons

A page length measures what arrived in one response. A total describes all
matching works and needs separate evidence. Treating provider failure as a
successful match makes both the UI and monitoring unreliable. The proposed
single catalog service gives every consumer the same definition of success.

A catalog lookup can suggest a book by title. Research answers need passages
that the reader is authorized to access, generation based on those passages,
and citations that the reader can verify. This dependency explains why identity
and ingestion precede RAG in the roadmap.

Suggested commit — `docs: audit Luma and plan the 2.0 migration`

## Phase 0 implementation baseline (historical)

- `src/Main.java`: standalone Java HTTP server with an embedded web interface,
  catalog search, and a templated recommendation endpoint. Starts on port 8080
  and uses Java 21 virtual threads.
- `public/index.html`: static web interface for the Netlify deployment.
- `netlify/functions/api.mts`: TypeScript catalog search and templated
  recommendation endpoints using Open Library.
- `netlify.toml`: static publishing and functions configuration.
- `package.json`: declares `@netlify/functions`; no build or test scripts.
- `README.md`: contains aspirational architecture and generic startup guidance
  that will need to be synchronized with the migration.

The React/Spring Boot application, persistence, authentication, document ingestion,
vector retrieval, model-backed answers, and target infrastructure are not yet
implemented. No automated test suite was found in the inspected project files.

## Known conflicts to address in an explicitly requested phase

- Both API implementations substitute a built-in catalog when retrieval fails;
  the responses do not clearly distinguish this fallback from live results.
- Search totals use an artificial minimum of 1,000 rather than an actual count.
- The ask endpoints generate templated recommendations, not model-backed RAG
  answers. Existing RAG-related claims must not be treated as implemented features.
- The Java and Netlify implementations duplicate responsibilities and must be
  considered when planning a migration that preserves working functionality.

## Completed: standards setup

- Created `AGENTS.md` with the user's engineering and phase workflow requirements.
- Created this progress tracker with an inspected baseline and known limitations.
- Validation: inspected repository file inventory, dependency manifest, deployment
  configuration, and relevant server code. Documentation-only changes; no
  application build or test run required.
- Runtime code and dependency versions were not changed.

## Legacy local execution

With Java 25 installed, run from the repository root:

```powershell
java src/Main.java
```

Open http://localhost:8080. Stop the server with Ctrl+C. If the server from an
earlier session is still running, use that instance or stop it before restarting.

The local Java server serves its own embedded page. The static Netlify page
requires the function routes as well. There is no npm start script. To inspect
the current Java search response from a second PowerShell terminal, run

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/api/search?q=magic%20realism&limit=2'
```

Compare the number of returned books with the requested limit and reported
total. The provider response can vary. The fallback and count issues remain open.

## Next phase

Wait for the next explicit phase request. Reinspect the checkout and review
the [roadmap](ROADMAP.md) before implementation.
