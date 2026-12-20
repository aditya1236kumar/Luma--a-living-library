# Testing Luma

## Test boundaries

Use Java 25, the backend Maven wrapper, Node 26.15.0 and the frontend lockfile. The commands below use PowerShell from the repository root. On Linux or macOS install `unzip` and use `sh ./mvnw` and `npm`. Keep secrets out of test configuration. The dev profile can read a parent `.env`, so use a clean checkout with no production settings. The automated checks need no external mail, catalog, OAuth or AI credentials.

| Layer | What a failure means |
| --- | --- |
| [Standalone contracts](backend/src/test/java/com/luma/library/LibraryUpdateTest.java) | A page count, date, status, or tag rule changed. These tests exercise the business check after Bean Validation. HTTP tests cover request binding and field constraints. |
| [MockMvc](backend/src/test/java/com/luma/books/discovery/CatalogControllerTest.java) | The catalog controller, service, cache or error advice exposed a wrong response. The provider is a Mockito double. These tests omit the security filter chain. |
| [Real HTTP](backend/src/test/java/com/luma/AccountTest.java) | Real Spring Security, CSRF, role refresh, session expiry, verification, password changes, private shelves, documents, journal, preferences and administrator isolation run through an embedded server. [Foundation checks](backend/src/test/java/com/luma/FoundationTest.java) cover CORS, health and OpenAPI. |
| [Persistence](backend/src/test/java/com/luma/DatabaseTest.java) | Flyway migration history or checksums, Hibernate mappings, repository pagination, constraints, transactions, pgvector shape, isolation or cascade rules changed. [Analytics](backend/src/test/java/com/luma/analytics/AnalyticsTest.java) exercises calendar boundaries and aggregates. |
| [Provider HTTP](backend/src/test/java/com/luma/books/discovery/OpenLibraryTest.java) | Local HTTP fixtures exercise parsing, errors, timeouts and retry behavior. Cached empty results and provider failures must remain distinguishable. |
| [Ingestion](backend/src/test/java/com/luma/documents) and [research](backend/src/test/java/com/luma/ai) | File validation, extraction, retry, ownership, vector ranking, evidence filtering, quota use and history are covered separately. An unauthorized document must be rejected before calling the model. |
| React components | [Search](frontend/src/features/catalog/SearchBox.test.tsx) and [session](frontend/src/features/auth/SessionProvider.test.tsx) use React Testing Library with jsdom, real routing and QueryClient instances. Component tests replace HTTP at the fetch boundary. |
| [Browser](frontend/e2e/reader.spec.ts) | A built SPA talks through Vite to the real Spring server and PostgreSQL. The test verifies persisted state after reload, including the exact cited page and excerpt. |

## Backend

The default database is a disposable Testcontainers instance of PostgreSQL 17 with pgvector. Start a Docker daemon with Linux containers. The standalone run does not need Docker.

```powershell
Push-Location backend
.\mvnw.cmd -B -ntp spotless:check -Pjunit5 test
.\mvnw.cmd -B -ntp -Pcoverage clean verify dependency:tree "-DoutputFile=dependencies.lock" "-DoutputType=text"
git diff --exit-code -- dependencies.lock
Pop-Location
```

The `junit5` profile pins Jupiter 5.14.2 for the standalone library, evidence and MockMvc tests. The full suite includes these contracts again under the Spring Boot managed Jupiter 6.0.3 engine. A compatibility run of Spring's extension under 5.14.2 failed with a missing `ExtensionContext.Store.computeIfAbsent` method. Keep the two runs separate and count each test once. Spotless checks trailing whitespace and final newlines across all Java sources. It uses Google Java Format with AOSP style on the three Java tests added in this phase. Applying that formatter to all earlier phases would create unrelated changes.

Use `backend/target/surefire-reports` for test diagnostics and `backend/target/site/jacoco/index.html` for per-class coverage. Run coverage with `clean` to prevent stale reports. Do not override `argLine` on a JaCoCo run. The profile instruments Luma classes only. The [performance workload](PERFORMANCE.md) and [live model evaluation](AI-EVALUATION.md) are separate opt-ins.

### Native database alternative

Without Docker, provision a **disposable** PostgreSQL 17 cluster with the pgvector extension available on loopback and a role allowed to create extensions. Set `DB_USER` and `DB_PASSWORD` in the test shell and append `"-Dluma.test.localPort=55434"` to the full verification and browser Maven commands. That option targets the `postgres` database on that local port. Use separate data directories from development and production. Tests write fixtures, run migrations and activate workers. Never point them at shared data. Run the suites sequentially. Throw away the test cluster after validation.

## Frontend and browser

```powershell
Push-Location frontend
npm.cmd ci
npm.cmd run format:check
npm.cmd run lint
npm.cmd run coverage -- --maxWorkers=2
npm.cmd run build
npm.cmd ls --depth=0
npm.cmd audit --audit-level=high
npx.cmd playwright install chromium
Pop-Location
Push-Location backend
.\mvnw.cmd -B -ntp "-Dluma.browser=true" "-Dtest=BrowserJourneyTest" test
Pop-Location
```

The build runs strict TypeScript checking, including the test and browser configuration. V8 writes `frontend/coverage/index.html` and `frontend/coverage/coverage-summary.json`. In CI use `npx playwright install --with-deps chromium`. If Chrome is already installed, skip browser installation and set `$env:LUMA_BROWSER_CHANNEL = 'chrome'` before the browser Maven command. Leave port 4174 available. Rebuild the frontend after edits.

[BrowserJourneyTest](backend/src/test/java/com/luma/ai/BrowserJourneyTest.java) starts Spring on a random loopback port and launches Playwright with the test proxy target. Run it through Maven. The SPA uses the real CSRF flow, session cookie, account endpoints, PostgreSQL writes, document worker, indexer, retrieval, citation checks and chat history. Only the test JVM replaces the mail sender, catalog provider and AI adapter. Verification and deletion links stay in a temporary directory. Browser tracing and screenshots are off to avoid retaining tokens. Treat local failure logs as private. Inspect `backend/target/playwright.log` on failure.

The keyboard and layout test checks the home page at 360, 768 and 1366 pixels and scans both themes. It also checks the curated collection heading structure. The reader journey uses 390 and 1280 pixels. It registers and verifies a synthetic account, signs in, searches the fixture catalog, favorites a work, changes status, saves 50 of 200 pages, checks the reloaded 25% progress and uploads an original TXT passage. It asks a question, reloads history, opens the page-one citation and compares the text to the upload. Deleting the document must remove the conversation. Signing out must block the private route. A successful run deletes its account.

Axe checks rendered pages. Width checks catch horizontal overflow. Keyboard checks exercise Escape and focus restoration. These checks cannot certify accessibility, visual layout, live provider quality, browser compatibility or screen-reader behavior. Review focus order, zoom, contrasting themes and touch targets manually on representative devices.

## Release checks and evidence

| Check | Result | Scope |
| --- | --- | --- |
| Phase 14 standalone Java rerun | Spotless and 17 JUnit 5 tests passed. | Evidence validation, MockMvc catalog endpoints and library updates. These overlap with the full suite. |
| Phase 14 frontend rerun | 47 tests in 15 files passed. ESLint, Prettier, strict TypeScript and the Vite production build passed. | Local working tree on Windows |
| Phase 14 application smoke | Readiness returned UP through the frontend proxy. Swagger UI returned HTTP 200. OpenAPI described 49 operations on 37 paths. | Built frontend and packaged development API with a native PostgreSQL database. Route presence alone does not prove authorization. |
| Phase 14 browser review | Home, curated collection, guest shelf changes, book details and theme switching exercised in Chrome. [Captures](README.md#application-screenshots) include 1440 × 960 and 390 × 844 viewports. | Guest records created for the review. No live model or external catalog was needed. |
| Phase 13 backend report reviewed in Phase 14 | 73 discovered, 70 passed, 3 opt-ins skipped, zero failures or errors. JaCoCo covered 1,688 of 2,087 lines and 854 of 1,287 branches. | Native PostgreSQL, V1–V13. Browser, performance and live evaluation opt-ins are separate. |
| Container path | Pending a Docker host. | A separate Java migration check on an older snapshot encountered 43 Testcontainers startup errors. See [progress](DEVELOPMENT.md). Native PostgreSQL checks do not verify container startup. |

## Historical coverage and verification on 20 December 2026

Both Playwright tests passed in headless Chrome through the opt-in Spring harness. Axe reported no violations on the scanned home, curated collection, registration, search results, library, documents and research states. The first run identified a missing heading level between the page heading and book titles. The search and curated grids now have level-two headings. The journey also exposed a race between the protected route and the logout redirect. Successful sign-out and account deletion now clear private queries, notify other tabs and replace the page with the home URL. Unexpected expiry still takes the reader to sign-in.

Measurements use a native PostgreSQL 17.12 cluster with pgvector on port 55434, Java 25 on Windows, Node 26.15.0 and the locked dependencies. The backend ran in an isolated copy of the sources to avoid inheriting development configuration. The regular suite discovered 72 tests. **69 passed, zero failed and three opt-ins were skipped** (browser, live models and performance). All 17 standalone contracts also passed on JUnit 5. The native run validated all 12 migrations. Vitest passed **47 tests across 15 files**. The strict build, ESLint, Prettier and npm dependency checks passed. The npm advisory audit returned zero known vulnerabilities at check time. The regenerated Maven tree matched the checked-in lock after normalizing line endings. This checks dependency drift. Phase 13 adds packaged dependency scanning to CI. See [deployment checks](DEPLOYMENT.md).

| Instrumented scope | Lines | Branches | Other counters |
| --- | ---: | ---: | --- |
| JaCoCo 0.8.14, regular backend suite | 1,681 / 2,079 (80.9%) | 847 / 1,277 (66.3%) | 85.3% instructions, 78.6% methods |
| Vitest V8, all frontend application TS and TSX | 379 / 1,440 (26.3%) | 407 / 1,709 (23.8%) | 27.2% statements, 17.7% functions |

| Selected backend package or client file | Line coverage | Branch coverage |
| --- | ---: | ---: |
| auth | 90.2% | 72.4% |
| books.discovery | 93.8% | 67.0% |
| library | 79.1% | 73.6% |
| documents | 72.7% | 55.8% |
| ai | 70.8% | 61.1% |
| analytics | 92.2% | 92.9% |
| recommendations | 97.8% | 70.8% |
| SearchBox.tsx | 90.9% | 82.4% |
| SessionProvider.tsx | 92.0% | 87.1% |
| Turn.tsx | 83.3% | 83.3% |
| research.ts | 96.6% | 75.0% |
| rank.ts | 100% | 91.1% |
| pagination.ts | 100% | 100% |

Line coverage records execution. Branch coverage measures which outcomes of decisions executed. Neither measures assertion quality. V8 includes unused application modules and omits tests and declaration files. Playwright runs against a separate production build. For example, `AccountPages.tsx` has zero measured Vitest lines even though registration and login run in Chrome. The PDF worker runs in a separate JVM. Interpret its behavior through ingestion assertions. Do not add browser counts to the coverage percentages.

The next high-value tests are failing storage operations and retry boundaries, rendered account and workspace errors, and provider cancellation. The Docker/Testcontainers path and hosted Actions job were not executed locally. No new live model, external email, Google OAuth, remote S3 or Open Library calls are part of these checks.
