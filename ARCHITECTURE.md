# Luma 2.0 architecture proposal

Phase 0 design · 20 December 2026

**Status — proposed target and current implementation.** The [legacy architecture](AUDIT.md#current-architecture) has two independent catalog implementations. Phase 1 introduced React, Spring Boot, readiness checks and pgvector. Phase 2 added [the library interface](docs/design.md). Phase 3 introduced [relational persistence](DATABASE.md). Phase 4 adds [session authentication](docs/authentication.md), account lifecycle, roles, private summaries and reading progress for the bundled catalog. Guest records stay in the browser. Phase 5 delivers [Open Library discovery](docs/discovery.md). Phase 6 adds [personal libraries and reading journals](docs/library.md) with versioned writes and owner checks. Phase 7 implements [private document ingestion](docs/ingestion.md). Phase 8 implements [document-grounded chat and retrieval](docs/research.md).

Phase 9 adds [content-based recommendations](docs/recommendations.md). Spring owns the saved choices and user-scoped library. React combines those records with public book metadata and calculates the ranked lists and their explanations in memory. No training service or cross-account behavior is required.

Phase 10 adds [reading analytics](docs/analytics.md). A transactional Spring service reads the authenticated reader’s activity. PostgreSQL aggregates counts and merges time ranges. Java handles calendar boundaries and streaks. The React dashboard displays the resulting daily series with Chart.js, accessible tables and a keyboard-operated heatmap.

Phase 11 adds [measured performance and reliability changes](PERFORMANCE.md). Request limits protect catalog access. The API validates sessions with one owner-and-role query and joins library metadata after paging. Durable queue admission uses PostgreSQL transactions. The browser loads route code on demand and scopes library data to the current reader and view.

## One application with explicit ownership

Ship one React interface and one Spring Boot service organized by business feature. A modular monolith keeps calls between features in one Java process. A library save and its book reference can share a database transaction, and a single service can enforce authorization before any retrieval. The tradeoff is that slow PDF processing shares resources with interactive requests. Bound worker concurrency and measure queue time before considering a separate worker deployment.

```mermaid
flowchart TB
    Reader[Browser] --> UI["React and TypeScript SPA"]
    UI --> Rank["Local content ranking and diversity"]
    UI -->|same-origin HTTPS| Edge["API routing"]
    subgraph Service["Java 25 Spring Boot modular monolith"]
        Web["Spring Security, validation and DTOs"]
        Identity[Identity]
        Catalog[Catalog]
        Library["Library and reading progress"]
        Docs["Documents and ingestion jobs"]
        Worker["Bounded PDFBox worker"]
        Research["Research and citations"]
        AI["Spring AI provider adapters"]
        Web --> Identity
        Web --> Catalog
        Web --> Library
        Web --> Preferences["Recommendation preferences and dismissals"]
        Web --> Analytics["Reading analytics and goals"]
        Web --> Docs
        Web --> Research
        Library -->|resolve work| Catalog
        Docs -->|claim queued job| Worker
        Worker -->|embed chunks| AI
        Research -->|embed question and generate| AI
        Research -->|authorized retrieval| Docs
    end
    Edge --> Web
    Catalog --> OL[Open Library]
    Identity --> DB[(PostgreSQL and pgvector)]
    Preferences --> DB
    Analytics --> DB
    Library --> DB
    Catalog --> DB
    Docs --> DB
    Worker --> DB
    Docs --> Files[Private file storage]
    Worker --> Files
    AI --> Models["Configured embedding and language providers"]
```

Arrows represent dependencies and data flow. Job records live in PostgreSQL. The worker polls and claims them independently of the upload request. The shared database does not grant every feature direct access to every table.

## Proposed folder structure

```text
/
├── AGENTS.md  AUDIT.md  ARCHITECTURE.md  DEVELOPMENT.md  ROADMAP.md  README.md
├── frontend/
│   ├── package.json  package-lock.json  vite.config.ts  tsconfig.json
│   ├── src/
│   │   ├── app/                 # router, providers and query client
│   │   ├── features/            # catalog, identity, library, documents, research
│   │   ├── shared/              # accessible controls, HTTP client and tokens
│   │   └── main.tsx
│   └── e2e/
├── backend/
│   ├── pom.xml  mvnw  mvnw.cmd  .mvn/
│   ├── src/main/java/com/luma/
│   │   ├── LumaApplication.java
│   │   ├── catalog/
│   │   │   ├── api/             # controllers and public DTOs
│   │   │   ├── application/     # search and work resolution
│   │   │   ├── domain/          # work identity and rules
│   │   │   └── infrastructure/  # provider and JPA adapters
│   │   ├── identity/
│   │   ├── library/
│   │   ├── documents/
│   │   ├── research/
│   │   └── shared/              # security configuration, errors and telemetry
│   ├── src/main/resources/db/migration/
│   └── src/test/java/com/luma/
├── docs/openapi/
├── compose.yaml
├── .env.example
└── .github/workflows/
```

Introduce packages when their feature needs them. Keep frontend component tests alongside components and backend tests under the matching feature. Keep the current root Node package separate from the Vite build until Netlify cutover. The existing files remain in place throughout Phase 0.

## Boundaries and decisions

| Area | Responsibility and reason |
| --- | --- |
| Web | React Router owns navigation and shareable public search state. TanStack Query keys include query, page and limit. Cancel superseded requests and clear private cache on logout or user change. Tailwind tokens preserve the paper, green, lime and orange palette. Use Framer Motion only where motion helps, with reduced-motion support. |
| API | Controllers validate requests and map DTOs. Services implement use cases and transaction boundaries. Spring Data JPA and Hibernate handle persistence. Keeping entities internal protects the API from schema changes and prevents accidental serialization of private fields. |
| Catalog | One Open Library adapter owns HTTP deadlines, response validation, work IDs, multiple authors, count semantics and link normalization. Resolve selected works for saving. Avoid mirroring the whole catalog or persisting searches by default. |
| Identity | Spring Security authenticates requests. Prefer same-origin, server-side sessions with secure HttpOnly cookies, SameSite policy, CSRF protection and logout invalidation. Keep public search anonymous. Require ownership checks in service queries even after authentication. |
| Library | Own the saved work, shelf and reading progress. Refer to catalog work IDs through the catalog service. Keep per-reader state out of shared metadata. |
| Documents | Own private file access, extraction, indexing state and owner-scoped retrieval. Use a private volume locally and private durable storage in production behind one interface. |
| Research | Ask only over authorized ready documents. Obtain evidence from the documents module and call configurable Spring AI adapters. Keep the ability to browse books when AI is disabled or unavailable. |

## Data model and lifecycle

[DATABASE.md](DATABASE.md) describes the implemented tables and constraints. Flyway owns the schema and Hibernate validates it. Catalog works live in `books` and editions carry ISBNs. Custom collections use `bookshelves` and `bookshelf_items`. One `reading_progress` row stores a reader's status and percentage for a work across all collections. Transactional services coordinate session writes and model-specific embeddings.

Each document belongs to a single reader. A chunk can have an embedding for each versioned model. PostgreSQL checks the vector length against the model registration. A model change can preserve existing vectors for rollback. Future search should benchmark exact retrieval within the authorized scope before introducing approximate indexes.

**Private ingestion.** PostgreSQL stores checksums, job status, retry times and leases. The asynchronous worker extracts text and records page-aware chunks. Deletion cascades run in the database and a durable queue retries object cleanup. A second worker indexes READY chunks for the configured embedding space. [The RAG diagram](docs/research.md#architecture) shows the authorization, ranking and attribution boundaries.

Do not save chat history by default. Store only the data required for the feature. Define retention and deletion for document content, backups and provider requests before private uploads launch.

## HTTP contract and proposed extensions

Publish OpenAPI alongside the first routes. Use JSON DTOs, stable error codes, explicit HTTP methods and bounded pagination. All proposed product routes use `/api/v1`. The paths below are relative to that prefix.

| Phase | Method and path | Contract |
| --- | --- | --- |
| 5 | `GET /books?q=…&page=1&limit=12` | Search with field and filter options. The response includes provider, cache status and a data object with returned count, total, total relation and paging. |
| 5 | `GET /books/{id}` | Return a work, selected edition and available metadata. Use `isbn` to request a matching edition. |
| 5 | `GET /suggestions?q=…` | Return up to five matching works. |
| 4 | `GET /auth/csrf`, `GET /auth/session`, `POST /auth/register`, `POST /auth/verify` | Fetch CSRF and session state. Request verification (202) and create the account (201). |
| 4 | `POST /auth/login`, `POST /auth/logout`, `GET /me` | Replace or invalidate the session (204), or return the current profile (200). See [account endpoints](docs/authentication.md#http-contract). |
| 4 | `GET /me/library`, `PUT /me/library/{key}`, `DELETE /me/library/{key}` | Page through the current reader's entries, save reading state or remove with version checks. |
| 7 | `POST /me/documents`, `GET /me/documents`, `GET /me/documents/{id}` | Accept bounded PDF or TXT uploads (202), list and poll. |
| 7 | `GET /me/documents/{id}/chunks`, `PUT /me/documents/{id}`, `POST /me/documents/{id}/retry`, `DELETE /me/documents/{id}` | Preview, edit metadata, retry a failed job, or revoke access and schedule file cleanup. |
| 8 | `POST /me/research/ask`, `GET /me/research/conversations/{id}` | Stream verified claim events and load the saved turn with its source links. |

**Search semantics.** `returned` always equals the length of `items`. Use a provider total only when valid. Distinguish `exact`, `estimate` and `unknown`, using null for unknown. An empty page beyond the last page can still have a nonzero total. A valid empty result is 200. Keep current default topic selection in the UI. Do not infer a count from page length or replace empty results with fixtures.

**Error semantics.** Return `application/problem+json` with status, title, stable code, safe detail, trace ID and optional field errors. Use 400 for invalid inputs, 401 for missing authentication, 403 for forbidden actions, 404 for absent or unowned private resources, 405 for unsupported methods, 413/415 for upload size/type errors and 429 for throttling. Distinguish invalid upstream responses (502), temporary unavailability (503) and timeouts (504). Limit retries to transient, safe operations within a deadline. Never cache errors or personal responses publicly.

## From PDF to cited answer

1. Authenticate, enforce upload quotas, check file signature, parseability and size limits. Store bytes privately. Record the document and job atomically in PostgreSQL and clean up orphaned files on failed registration.
2. A worker claims a job with a lease. PDFBox extracts text with page boundaries under time and memory limits. Report an explicit failure for unsupported, encrypted or image-only PDFs when text cannot be extracted. Persist extraction status separately from indexing readiness.
3. Split text into ordered chunks with page references. Embed individual chunks. On retry, reuse the same document and version keys. Publish `INDEXED` after all chunks for the active version are embedded. A failed or partial job cannot appear in retrieval.
4. Derive the owner from the session. Validate every requested ID before model calls. Filter by owner, requested IDs, ready state and index version in the retrieval query. Keep uploaded text separate from system instructions. Send only necessary evidence to configured providers under the disclosed data policy.
5. Return INSUFFICIENT or UNVERIFIED with no citations when support is missing. For an answer, map references back to the retrieved chunks and verify page and excerpt provenance. Reject unsupported references. Evaluate factual support separately, since a valid chunk ID alone cannot prove an answer.
6. On deletion, exclude the document immediately, prevent late worker writes, remove its chunks and jobs, and retry private file cleanup. Test deletion during ingestion as well as after indexing.

## Migration and deployment strategy

1. **Establish a baseline.** Capture tests for useful legacy flows and explicit corrections for F1–F4. Keep the existing Java port 8080 free of conflicts by using a distinct local port for the new backend during migration. Pin compatible Java, Node, Spring Boot and build tooling after checking their supported combinations. Verify Spring AI compatibility again before adding it.
2. **Replace the catalog path.** Implement one Spring service behind versioned routes. Provide temporary adapters for `/api/search` and `/api/ask` when needed by existing clients. Preserve work links and fields, use honest suggestion wording and propagate empty/error outcomes. Update consumers to handle these states before switching traffic. Do not copy the artificial total or eight-book fallback into the new service.
3. **Switch the interface.** Compare the React preview against both existing pages for search, topic filters, suggestions, mobile layout and links. Use a Vite development proxy and route production `/api/*` to Spring before the SPA fallback. If retaining Netlify for static hosting, publish the Vite output and ensure legacy function routes cannot intercept migrated paths. Verify both direct page refreshes and API errors.
4. **Control cutover.** Switch traffic only after preview checks, retaining a known working release and routing configuration. On failure, restore the previous compatible UI and API pair or disable the affected flow. Never send private traffic to legacy handlers. Retire duplicate code in a separately authorized change after consumers migrate and rollback is rehearsed.
5. **Add state incrementally.** Keep guest data local until an authenticated reader explicitly opts into an import. Test clean installs and upgrades. Add compatible schema changes first, backfill if necessary and defer destructive changes until old releases are retired. Take and restore a backup before high-risk upgrades.
6. **Operate and measure.** Use Docker Compose locally and GitHub Actions for clean builds, tests, migrations, contract checks and preview smoke tests. Supply configuration and secrets at runtime. Track request IDs, latency, provider errors, empty searches, job failures and citation quality without logging questions, credentials or file contents. Keep public discovery usable during AI outages.

## Decisions to confirm before the relevant phases

The hosting provider, production file store, model providers, data retention period, upload limits and service performance targets are open. Choose them against measured usage, cost and privacy requirements. The folder names, session approach, work-level reading progress and versioned endpoints above are design recommendations. No infrastructure or dependency versions were changed in Phase 0.
