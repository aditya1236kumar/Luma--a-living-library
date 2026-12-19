# Luma 2.0 roadmap

Phase 7 adds [private document ingestion](docs/ingestion.md). Phase 6 adds [personal libraries](docs/library.md). Phase 5 delivers [Open Library discovery](docs/discovery.md). The original proposals for a hosting cutover and document ingestion remain deferred. Later implementation requires an explicit request. [DEVELOPMENT.md](DEVELOPMENT.md) records progress. [AUDIT.md](AUDIT.md) defines the findings and [ARCHITECTURE.md](ARCHITECTURE.md) defines proposed contracts.

## Priorities and dependencies

| Priority | Phases | Why this order |
| --- | --- | --- |
| P0 — Accurate discovery | 5 and future cutover | A reader must be able to distinguish real books, zero matches and an unavailable catalog before saving live results. |
| P1 — Personal library | 3–4 | Durable, isolated user data provides value independently of AI and establishes ownership for uploads. |
| P1 — Document research | 7 and deferred retrieval | Extract and verify source text before evaluating generated answers. Access control precedes all private retrieval. |
| Release requirement | 7 | Verify restore, rollback, privacy, reliability and operating cost before production release. Apply tests and security controls throughout. |
| Deferred | Unscheduled | Redis, separate worker services, OCR, chat history, additional catalog providers and advanced ranking need a measured problem or explicit product requirement. |

The legacy README's four broad phases are historical context. This proposal moves tests, API contracts and security earlier because the current system can report success for incorrect data and private content needs ownership from day one.

## Completion rules for implementation phases

Before coding, inspect the checkout and dependencies, identify conflicts and explain the design. For each phase, preserve existing working flows, add meaningful automated coverage and run the relevant clean builds, tests and validation. Record changed files, evidence, local run instructions, remaining limitations, key engineering lessons and a suggested commit in the tracker. Update the README and OpenAPI when behavior changes. Report blocked checks explicitly. Stop at the requested phase boundary.

## Phase 0 — Audit and architecture

**Status** — documentation delivered. No application changes.

- [x] Inventory both UIs, both APIs, external calls, dependency manifests, deployment configuration and missing practices.
- [x] Reconcile README claims with code and record concrete evidence for counts, fallbacks, recommendations and missing persistence.
- [x] Diagram current and proposed execution paths. Specify proposed folders, ownership, schema, API behavior, migration and rollback.
- [x] Provide a prioritized roadmap with acceptance criteria and a progress tracker. Preserve application files and existing documentation.

## Phase 1 — Reproducible foundation

**Implemented and exercised locally.** Docker Engine and hosted CI execution remain outstanding.

- [x] Build a Java 25 Spring Boot service via Maven Wrapper and a React TypeScript client via Vite. Record compatible tool and dependency versions, lockfiles and commands. Align IDE, compiler and CI on Java 25.
- [ ] Repeat the builds in a clean checkout on a hosted runner.
- [ ] Docker Compose starts PostgreSQL. Flyway applies a baseline on an empty volume and a second startup succeeds without reapplying it. Use environment configuration with a secret-free example.
- [x] A health endpoint and minimal web shell work together on documented ports while the original prototype remains runnable. Verify a database outage is reflected in readiness.
- [ ] GitHub Actions runs backend tests, frontend type checks, lint, tests and production builds. Publish the initial OpenAPI contract and prove a failing check blocks a passing build.
- [x] Correct README startup and feature claims, label the legacy limitations and remove unsupported claims from the new shell. Record browser behavior to preserve and fixture cases for F1–F4 in the [audit](AUDIT.md).

## Phase 2 — Digital library interface

- [x] Design the landing page, discovery, book detail, personal library, Ask Luma, dashboard, account forms, profile, settings and document workspace.
- [x] Share design tokens and components. Support keyboard navigation, small screens, theme switching and reduced motion.
- [x] Search a curated real collection, track local reading progress and show accurate unavailable states for features awaiting services.
- [x] Exercise navigation, accessibility, empty states and screen sizes in a browser.

## Phase 3 — Database and persistence

- [x] Add versioned PostgreSQL migrations, JPA entities and repositories for the catalog, users, reading, private documents, chat and goals.
- [x] Enforce uniqueness, owner consistency, valid progress and model dimensions in PostgreSQL. Test rollback, stale writes, pagination and delete behavior.
- [x] Provide idempotent local fixtures, an [ER diagram and database guide](DATABASE.md), and a Testcontainers suite.
- [x] Run the suite against isolated PostgreSQL with pgvector and verify the dependency tree.
- [ ] Confirm the default Testcontainers run on a Docker host. The local machine lacks Docker.

## Phase 4 — Authentication and authorization

- [x] Register through verified email, sign in and out, recover access and delete an account with an emailed confirmation.
- [x] Support Google OIDC and verify the authorization redirect, identity rules and failure cases with test inputs.
- [x] Enforce USER and ADMIN access, CSRF, restricted CORS, session expiration, hashed passwords, single-use tokens and throttling.
- [x] Protect routes and isolate account data across sign-in, logout and account changes. Keep anonymous discovery and guest reading available.
- [x] Verify owner checks for library writes, bookshelves, documents, notes, conversations and reading sessions, including administrator access.
- [x] Document SMTP, Google configuration and development email testing in [the account guide](docs/authentication.md).
- [ ] Before deployment, verify the configured Google client and external mail provider in staging. Exercise a backup restore with saved entries.

## Phase 5 — Book discovery

- [x] Search Open Library publicly by title, author, subject and ISBN. Support genre, first publication year, language, sorting and pagination.
- [x] Return provider totals separately from page counts. Exercise exact, unknown and estimated totals, malformed data, empty responses and out-of-range pages.
- [x] Bound request deadlines, retries, provider request rate and in-process caches. Exercise slow requests, throttling and server failures with a local mock.
- [x] Implement debounced suggestions, related titles, edition metadata, reading links and clearly labeled editorial collections. Test stale query separation in Chrome.
- [x] Save and reload works with no ISBN. Keep guest and authenticated libraries separate. Preserve explicit curated search.
- [x] Remove false totals and unrelated fallback responses in the original Java and Netlify sources.
- [ ] Before public cutover, verify production routing, deployment rollback, shared provider quotas and the remaining original-site consumers.

## Phase 6 — Personal library

- [x] Keep exactly one reading status per account and work. Support Favorites, tags and custom shelves without duplicating progress.
- [x] Persist pages, dates, sessions, notes, bookmarks, ratings and reviews. Validate progress and duplicate entries.
- [x] Provide personal search, filters, pagination, grid and list views, a reading editor and optimistic updates with rollback.
- [x] Exercise owner isolation, shelf deletion, conflicts and invalid inputs against PostgreSQL.

## Phase 7 — Private document ingestion

**Depends on Phase 4.** Establish which passages exist and who may read them.

- [x] Authenticate uploads and restrict listing, renaming, folder assignment, deletion and passage preview to owners.
- [x] Accept bounded text PDFs and UTF-8 TXT with real upload progress. Detect per-account duplicates and label corrupt, encrypted and OCR-required files.
- [x] Persist clean page-aware chunks with adjustable overlap. Recover expired claims and suppress results after deletion.
- [x] Exercise local storage, retries, cleanup after account deletion, and S3-compatible calls against a loopback fixture.
- [ ] Validate provider policies, retention, physical deletion and operational limits against a deployment bucket before public use.


## Deferred — Semantic retrieval and cited research

**Depends on private ingestion.** Connect configurable Spring AI providers to pgvector storage after source text and access controls are verifiable.

- [ ] Verify model, vector dimensions and version compatibility during indexing and query. Exercise a failed reindex and recovery without mixing versions. Verify the configured providers with an approved non-sensitive sample.
- [ ] For known questions, retrieve expected passages using owner and document filters. A cross-user or deleted document never appears in candidates, model context or citations. Reject unauthorized IDs before external calls.
- [ ] Each successful response links to supporting text and page numbers. A reviewer can open the source and check the answer. Reject invented references, and report insufficient evidence for unsupported questions.
- [ ] Test provider failure, missing configuration and instructions embedded in PDFs. No templated answer replaces a failed generation. Catalog and saved library still work.
- [ ] Create a versioned evaluation set with answerable and unanswerable cases. Agree on thresholds before evaluating, then record retrieval recall, citation support, abstention, latency and cost against them.

## Deferred — Production readiness

**Depends on Phase 7 and the deferred research capabilities for the complete product.** Demonstrate repeatable operation before claiming production readiness.

- [ ] Build versioned Docker images from a clean checkout. Deploy to staging with secrets supplied at runtime. Verify HTTPS, origin policy, API routing, private storage and health checks.
- [ ] Run end-to-end discovery, account, progress, upload, citation and deletion checks in staging. Review accessibility and dependency findings. Resolve release blockers and document residual risks.
- [ ] Set performance and cost targets before load testing. Exercise provider degradation, queue saturation and rate limits. Confirm alerts fire and diagnostic logs omit credentials, private text and questions.
- [ ] Restore database and file backups together, verify access boundaries and rehearse a compatible application rollback. Record recovery time and data loss against agreed objectives.
- [ ] Publish verified runbooks, OpenAPI, setup and support instructions. Record release evidence and get deployment authorization before publishing to production.

## Technical risks to track

| Risk | Detection and mitigation | Phase |
| --- | --- | --- |
| Duplicate implementations drift during migration | Compare contracts and preview requests. Keep routing reversible until all consumers migrate. | 1–3 |
| A provider schema or quota change appears as an empty search | Validate payloads, enforce deadlines and track empty responses separately from provider errors. | 2 |
| Catalog data becomes unsafe markup or misdirected links | Render text as text, allow validated work links and cover these paths in browser tests. | 2–3 |
| Session, cache or query exposes another reader's data | Scope reads and writes to the caller, test with two users, clear client state and check response headers. | 4–6 |
| Expensive PDFs block interactive requests | Bound file size, job concurrency, memory and retries. Monitor queue age and interactive latency. | 5–7 |
| A model change invalidates stored vectors or produces unsupported answers | Version embeddings, stage reindexing, validate citations and evaluate evidence quality before switching. | 6 |
| Data or access controls are lost during rollback | Use compatible migrations, keep private routes away from legacy code and verify restores against real application flows. | 4–7 |
