# Luma 2.0 technical audit

## Phase 14 portfolio review · 21 December 2026

The strongest interview examples are owner-scoped retrieval, document deletion across two storage systems and the measured cost of deep library pagination. Start with [the code and test map](ARCHITECTURE.md#follow-a-request). The findings below distinguish working behavior from remaining risks.

| Review area | Evidence and finding | Next decision |
| --- | --- | --- |
| Release readiness | [Native checks](TESTING.md#release-checks-and-evidence) exercised the packaged API, frontend and PostgreSQL. [Netlify](netlify.toml) still serves the original site. | Verify image builds, HTTPS and a coordinated database and object restore on an isolated host before publication. |
| AI quality | [Six local examples](AI-EVALUATION.md) exercise real embedding, retrieval and generation. All four answerable questions retrieved their source, but the prompts were tuned on these examples. | Evaluate unseen documents and multi-page citations before drawing conclusions about accuracy. |
| Discovery and recommendations | [Live search](docs/discovery.md) separates provider failures from empty results. [Ranking](docs/recommendations.md) uses a limited editorial pool and synthetic evaluation profiles. | Compare future rankings with genuine consented feedback. Avoid claims about real reader satisfaction. |
| Performance | [Local repeat](PERFORMANCE.md#repeat-comparison) shows lower p95 for deep pagination and higher p95 for the first page and analytics. | Benchmark diverse libraries and production-like concurrency before committing to latency targets. |
| Accessibility | Direct navigation to `/library` and `/collection` in the Chrome review displayed the correct screens but left the tab title at “Book details · Luma”. [LibraryLayout](frontend/src/layouts/LibraryLayout.tsx) reads the heading on path changes and has a generic fallback while lazy content loads. | Assign titles from route metadata or update them after content renders. Test tab titles on initial loads and client navigation. |
| Maintenance | Runtime imports, build and test scripts, Spring configuration, [Maven dependencies](backend/pom.xml) and the [legacy Netlify import](netlify/functions/api.mts) justify retaining both package trees. | Retire the original application only after an approved cutover. No direct dependency was confirmed safe to remove. |

The review replaced the proposal-only architecture, consolidated the evaluation report, corrected outdated setup and upload descriptions and pinned benchmark reconstruction to the measured source revision. See [the progress record](DEVELOPMENT.md#phase-14-record) for verification limits.

## Historical prototype audit

Phase 0 · 20 December 2026 · local branch `main` at `1312902`

This is a historical snapshot. Phase 1 updated the [README](README.md) and added a separate monorepo foundation. See [DEVELOPMENT.md](DEVELOPMENT.md) for current behavior. Line references for the README and the original search implementations point to the audited revision. [Phase 5](docs/discovery.md) addressed the catalog totals and fallback behavior.

**Luma is a public book discovery prototype.** It can search Open Library and display work links. Asking a question runs another catalog search and inserts titles into a fixed sentence. The repository contains no persistent library, document ingestion, semantic index or model call.

The largest correctness problem is that a catalog failure looks like a successful search. Fix this before using discovery data for saved books or recommendations. [Architecture](ARCHITECTURE.md) describes the proposed replacement. [Roadmap](ROADMAP.md) gives the verification criteria. All findings below describe the inspected baseline.

## Current architecture

```mermaid
flowchart TB
    B[Browser]
    subgraph Local["Local Java process on port 8080"]
        JH["Main.PAGE with inline CSS and JS"]
        JA["JDK HttpServer search and ask"]
        JP["HttpClient and handwritten JSON parser"]
        JF["Eight built-in books"]
        JH -->|relative API calls| JA
        JA --> JP
        JP -->|empty or failure| JF
    end
    subgraph Site["Configured Netlify deployment"]
        NH["public/index.html with inline CSS and JS"]
        NA["api.mts search and ask"]
        NP["fetch and JSON decoding"]
        NF["Eight built-in books"]
        NH -->|relative API calls| NA
        NA --> NP
        NP -->|empty or failure| NF
    end
    B -->|local page| JH
    B -->|hosted page| NH
    JP -->|GET| OL[Open Library Search]
    NP -->|GET| OL
```

These are alternative execution paths. Java embeds its own page and never reads `public/index.html`. The function runs independently of Java. Each backend constructs its own book responses and recommendation text. Editing one copy leaves the other unchanged.

## Findings in priority order

| ID | Impact and evidence | Recommended action |
| --- | --- | --- |
| F1 · Critical | Both APIs return `total = max(page length, 1000)`. The length never exceeds 24, so every successful search reports **1,000**. See [Java L40–53](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L40) and [function L63–68](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/netlify/functions/api.mts#L63). | Keep the number returned separate from the provider total. Represent unavailable totals explicitly. |
| F2 · Critical | Empty results and retrieval failures both yield eight fixed works regardless of query, page or limit. Both pages label them “live catalog”. See [Java L86–102](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L86), [fixture L161–175](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L161) and [function L5–49](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/netlify/functions/api.mts#L5). | Return an empty list for a valid miss and an actionable error for a failed lookup. Confine sample books to labelled development fixtures. |
| F3 · Critical | Ask requests five hits, praises the first as a “strong match”, names up to two others and returns every hit as a source. Fallback always recommends *The Left Hand of Darkness*. The empty-context message is effectively unreachable. See [Java L56–84](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L56) and [function L71–83](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/netlify/functions/api.mts#L71). | Describe this feature as catalog suggestions. Remove confidence claims. Reserve research answers for retrieved passages with traceable citations. |
| F4 · High | Valid JSON can lose data in Java. The embedded page also inserts provider fields into HTML without escaping. See parser checks below and [Java L251](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L251). | Use a JSON library, validated provider DTOs, text rendering and validated work URLs. |
| F5 · High | The two stacks already differ in input handling, timeouts, caching and UI error states. Neither exposes reliable failure information. | Establish contract tests and migrate both clients to one service before retiring duplicate paths. |
| F6 · High | No database, identity, access control, document store or per-user state exists. Both APIs allow wildcard origins. The function marks answers publicly cacheable. | Establish user isolation and private response policies before accepting personal data. |
| F7 · High | No automated tests, CI workflows or executable build instructions for the claimed architecture. | Correct onboarding, introduce reproducible builds and run regression tests from the first implementation phase. |
| F8 · Medium | Unsourced statistics, inaccessible controls and competing requests can mislead readers. | Preserve the visual identity while replacing the page with tested, accessible interactions. |

## Evidence from local checks

The audit exercised the running local Java server and invoked the exported function directly in Node with an in-memory replacement for `fetch`. The function checks used synthetic inputs and did not reach a deployed site. Each search used `limit=2`.

| Path or simulated provider response | Observed result |
| --- | --- |
| Java `GET /` | HTTP 200 and the Luma HTML page |
| Java `POST /api/query` | HTTP 404 |
| Java `GET /api/search?q=magic%20realism&limit=2` | HTTP 200, eight books beginning with *The Left Hand of Darkness*, total 1,000. Consistent with fallback. The upstream cause is hidden. |
| Function with two test works and `numFound=73` | Search returned two books and total 1,000. Ask called the first a strong match. |
| Function with `docs=[]` and `numFound=0` | Search returned eight books and total 1,000. Ask returned eight sources and the same strong-match wording. |
| Function with HTTP 503, a thrown timeout simulation, or invalid JSON | Each case reproduced the empty-result behavior on both routes. All ten function responses across the five scenarios returned 200 and `public, max-age=60`. |

A separate JShell check passed this synthetic JSON to `Main.parseDocs` in memory.

```json
{"docs":[{"title":"Sample","author_name":[],"key":"/works/TEST"}]}
```

The parser assigned the string `key` as the author because the array scan continued past the closing bracket. Adding a space between `"docs":` and `[` returned zero books. JSON permits that space. The literal marker at [L106](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L106) misses it, which can turn valid provider data into fallback recommendations. These checks establish parser behavior without attributing the live result to a specific cause.

## Frontend review

[Static page L7–40](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/public/index.html#L7) and [embedded page L216–258](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/src/Main.java#L216) share a paper background, serif headings, green and lime accents, orange star, decorative orb and responsive grid. Both use native forms, preset topic buttons, a default “magic realism” search, loading cards and links to Open Library. Preserve these recognizable elements and the ability to explore without signing in.

- Each page contains inline CSS and JavaScript. There is no component system, router, client data cache or frontend build. Search has no page controls. Work cards show gradient title panels even though both APIs construct cover URLs.
- The visible result count uses `books.length`. The artificial `total` affects API consumers but is **not** the number displayed on the grid. The hero's `34M+` works and `240+` countries are separate hardcoded claims without a source or refresh mechanism. The infinity symbol is decorative.
- Both pages parse JSON without checking HTTP success. A search exception clears cards and displays a generic message. The previous caption can remain. A failed Ask request can leave the Java page saying “Thinking” indefinitely. The static page catches failures and displays a retry message.
- Multiple searches can finish out of order. A free-text search can leave the previous topic highlighted. Neither UI distinguishes unavailable data from no matches. Source titles are plain text with no supporting passage.
- The static page escapes book fields using `esc`. Java's HTML interpolation can interpret external text as markup. Both use `textContent` for the final answer. Treat catalog metadata as untrusted and validate links separately from text.
- Grid breakpoints at 850 and 520 pixels provide basic responsiveness. Navigation disappears at the smaller breakpoint. Inputs rely on placeholders, suppress focus outlines and lack explicit labels. Status changes lack live announcements and topic selection is visual only. Keyboard, reflow and contrast still need browser checks.

## API and integration inventory

| Browser request | Existing response |
| --- | --- |
| `GET /api/search?q=…&page=1&limit=12` | `query`, `page`, `books` and `total`. Missing query defaults to “classic literature”. Both cap the requested limit at 24. |
| `GET /api/ask?q=…` | `answer` and `sources`. A missing question defaults to “What should I read?”. The complete question is sent to Open Library as search text. |
| Book in either response | String fields `title`, `author`, `year`, `cover` and `key`. The last field is a full URL. Only the first author is used. Missing identifiers can create a link to the provider homepage. |

Both clients URL-encode input. Both servers call `https://openlibrary.org/search.json` with query, page, limit, selected fields and a demo user agent. They request `subject` but discard it. They construct Open Library work links and Covers URLs. Neither performs a second lookup for full text, calls an AI service or records the user's collection.

| Concern | [Java](src/Main.java) | [Netlify](netlify/functions/api.mts) |
| --- | --- | --- |
| Routing | JDK context prefix matching for APIs, exact home path, fixed port 8080 and virtual thread executor. | One exported handler, two configured paths and exact pathname checks. |
| Validation | `Integer.parseInt` falls back on malformed numbers but allows zero and negatives. Blank query preserved. Duplicate values overwrite earlier ones. | Positive numeric prefixes are accepted by `parseInt`, nonpositive values default, empty query defaults and first duplicate wins. |
| Upstream handling | Shared HTTP client, no explicit request deadline or status check. Manual parsing and partial JSON escaping can mishandle control characters or escaped strings. | Eight-second abort signal, checks `res.ok` and uses native JSON. Maps `any` values without checking the payload shape. |
| Error reporting | Exceptions swallowed, including interrupted requests. Startup message only. Plain-text 404 for unknown home paths. | Retrieval errors swallowed. Plain-text 404 in unmatched handler branch. No diagnostic logging. |
| Response policy | Wildcard CORS even on the HTML page. | Wildcard CORS and public 60-second caching for both JSON endpoints, including fallback. |

Neither handler enforces GET, caps text length, limits request frequency, or returns a consistent validation error. Questions in URLs can appear in access logs and are forwarded externally. This matters before extending Ask to private content. No sharing of private documents was observed because uploads do not exist.

## Structure, dependencies and delivery

- [Java source](src/Main.java) combines transport, query parsing, provider access, JSON, domain data, presentation and HTML in one class. JDK 21 virtual threads support concurrent requests but leave upstream latency unbounded. No Maven/Gradle build, wrapper, Spring configuration or external Java libraries exist.
- Local IntelliJ metadata (`.idea/misc.xml`) selects JDK 24 while `prime.iml` inherits that SDK and marks `src` as source. The inspected Java runtime was 21. Align IDE, compiler and CI on the requested Java 21 target.
- [package.json](package.json) declares a private ES module package with only `@netlify/functions@^6.1.2` as a development dependency, imported for the `Config` type. [Lockfile v3](package-lock.json) resolves functions 6.1.2, cache 4.2.2, types 3.3.1 and runtime-utils 3.1.0. All four declare Node ≥22.12.0. No project Node pin, npm scripts, TypeScript configuration, lint or test command exists.
- [netlify.toml](netlify.toml) publishes `public` and selects `netlify/functions`. Routing is declared by the function at [L89](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/netlify/functions/api.mts#L89). The config has no Java launch step, explicit frontend build, runtime pin, SPA rewrite or deployment verification. Opening the HTML file alone cannot serve the APIs.
- [.gitignore](.gitignore) covers IDE outputs, Node modules and most Netlify state. It lacks explicit local environment, future Maven target and Vite output exclusions. Add appropriate exclusions and a safe example environment file before introducing credentials.
- No database driver, schema, migrations, durable storage, local browser persistence, user sessions or backup mechanism was found. No automated tests, CI, OpenAPI contract, health probes, structured telemetry, container definitions or deployment rollback procedure were found in the repository.

## README reconciliation

| [README](README.md) section | Evidence and required clarification |
| --- | --- |
| [Overview and features](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L27) | The present-tense claims about stored documents, semantic retrieval, AI answers and clean separation go beyond the catalog prototype. Label them as goals. |
| [Architecture](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L67) | The diagram describes chunking, embeddings, a vector store and an LLM. None exists. Show the actual paths above alongside the target design. |
| [Tech stack](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L105) | HTML, CSS, JavaScript and Java are accurate but omit the TypeScript function. Spring Boot and MySQL are absent. PostgreSQL with pgvector is planned. |
| [API example](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L121) | The example is qualified as illustrative. Neither implementation exposes `POST /api/query` or reads its JSON body. Document the two existing GET calls and sample book fields. |
| [Getting started](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L165) | Database and model settings are unused. The conditional Maven example cannot run without a POM. Use [current startup instructions](DEVELOPMENT.md) and explain the separate Netlify path. |
| [Hero](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L4), [showcase](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L157) and [tree](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L198) | Both referenced PNGs are missing. The illustrative tree omits the actual static site, function and Node manifests. |
| [Checklist and roadmap](https://github.com/aditya1236kumar/Luma--a-living-library/blob/1312902/README.md#L219) | Unchecked RAG and test items acknowledge missing work despite the earlier feature claims. Deployment configuration is partially present. Use a verified progress tracker and distinguish examples from shipped functionality. |

## Scope limits

This review covers the local checkout, manifests, code, configuration and the targeted checks above. It does not establish hosted deployment health, provider availability, dependency advisory status, browser accessibility conformance or load capacity. No deployment, database setup or application changes were made. README corrections remain proposed.
