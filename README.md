# Luma — A Living Library

A personal reading library and document research app built with React, Spring Boot and PostgreSQL. Find books, keep a reading journal and ask questions about private documents with links back to the source passages.

[Run locally](#start-luma-20-locally) · [Architecture](ARCHITECTURE.md) · [Test results](TESTING.md) · [Performance](PERFORMANCE.md) · [AI evaluation](AI-EVALUATION.md)

![Luma home page in the light theme](docs/screenshots/home.jpg)

## Why build Luma?

A reading list can tell you which book to open next. It rarely tells you where you saw a particular claim. Luma connects discovery and reading history with a separate workspace for material you have permission to upload. Saving a catalog entry stores metadata. It never supplies the text of that book to the model.

**Demo availability** — There is no verified public Luma 2.0 URL. The existing Netlify configuration serves the [earlier prototype](docs/setup.md). To explore without an account, start the app, visit the [collection](http://localhost:5173/collection), bookmark a book and adjust its progress in [My library](http://localhost:5173/library).

## Application screenshots

| My library · light | Book details · dark |
| --- | --- |
| [![Guest shelves with three books and reading progress](docs/screenshots/library.jpg)](docs/screenshots/library.jpg) | [![Dune with a cover, edition details and related picks](docs/screenshots/details.jpg)](docs/screenshots/details.jpg) |

[View the mobile collection at 390 × 844](docs/screenshots/mobile.jpg). All four screenshots come from the local production frontend build in Chrome. The covers come from Luma’s 20-book [curated collection](docs/design.md). The three shelf entries and their progress were entered through the guest UI for this demonstration.

## What works

| Capability | Behavior and boundaries |
| --- | --- |
| [Book discovery](docs/discovery.md) | Search Open Library by title, author, ISBN or subject. Filter by genre, language or publication year. Provider errors, empty results and the curated collection are separate states. |
| [Accounts](docs/authentication.md) | Email verification, login, password recovery, profile changes, account deletion and optional Google sign-in. Spring Security uses cookie sessions and CSRF protection. |
| [Personal library](docs/library.md) | Guests save in their browser. Accounts persist shelves, tags, progress, sessions, notes, bookmarks, reviews and ratings in PostgreSQL. |
| [Reading dashboard](docs/analytics.md) | Activity calendar, trends, streaks, achievements and goals use recorded reading activity. Time comes from logged sessions. |
| [Recommendations](docs/recommendations.md) | A deterministic content ranker explains suggestions using reading signals and preferences. Dismiss titles or reset personalization. |
| [Document workspace](docs/ingestion.md) | Upload, organize, preview and delete private TXT and text-based PDF files up to 10 MiB. Processing runs asynchronously. Scanned pages need OCR elsewhere. |
| [Ask Luma](docs/research.md) | With configured models, ask follow-ups, summarize, compare selected sources, extract concepts and generate study questions. Inspect citations in conversation history. AI is off by default. |

## Technology and architecture

| Layer | Implementation |
| --- | --- |
| Web | React 19, strict TypeScript, Vite, Tailwind CSS, React Router, TanStack Query, Chart.js |
| API | Java 25, Spring Boot 4, MVC, Security, Validation, JPA/Hibernate, JDBC, Caffeine, Actuator, springdoc |
| Data and AI | PostgreSQL 17, pgvector, Flyway, PDFBox, Spring AI, OpenAI-compatible model endpoints |
| Delivery | Maven Wrapper, npm lockfile, Docker Compose, Caddy, GitHub Actions |

```mermaid
flowchart LR
  Browser["React in the browser"] --> Proxy["Vite in development or Caddy in containers"]
  Proxy -->|"/api"| API["Spring Boot modular monolith"]
  API --> PG[("PostgreSQL + pgvector")]
  API --> Catalog["Open Library"]
  API --> Mail["SMTP"]
  API --> Store["Local files or private S3"]
  API --> Workers["In-process workers"]
  Workers --> Store
  Workers --> PG
  Workers --> Embed["Embedding endpoint"]
  API --> Embed
  API --> Chat["Chat endpoint"]
```

The [architecture guide](ARCHITECTURE.md) maps request paths to source files and explains where data crosses a trust boundary.

### Database relationships

This slice follows a reader from a book to a reading session and from an uploaded document to a cited answer. See the [full ER diagram and indexing decisions](DATABASE.md#entity-relationships) for the rest of the schema.

```mermaid
erDiagram
    users ||--o{ reading_progress : tracks
    books ||--o{ reading_progress : concerns
    reading_progress ||--o{ reading_sessions : records
    users ||--o{ documents : owns
    documents ||--o{ document_chunks : contains
    document_chunks ||--o{ chunk_embeddings : represents
    users ||--o{ chat_conversations : opens
    chat_conversations ||--o{ chat_messages : contains
    chat_messages ||--o{ chat_citations : cites
    document_chunks ||--o{ chat_citations : supports
```

### Retrieval-augmented generation

```mermaid
flowchart TD
  File["Authorized PDF or TXT"] --> Extract["Extract text and preserve page numbers"]
  Extract --> Chunks["Split into overlapping passages"]
  Chunks --> Embed["Embed each passage"]
  Embed --> DB[("pgvector")]
  Ask["Question + selected documents"] --> Check["Check ownership, readiness and quotas"]
  Check --> Query["Embed the question"]
  Query --> Rank["Rank authorized passages by cosine similarity"]
  DB --> Rank
  Rank --> Enough{"Relevant evidence?"}
  Enough -->|No| Stop["Report insufficient context"]
  Enough -->|Yes| Model["Send bounded numbered excerpts to chat model"]
  Model --> Verify{"Can the answer be attributed?"}
  Verify -->|Yes| Show["Stream checked claims and link to passages"]
  Verify -->|No| Reject["Withhold unverified output"]
```

A vector is a numeric representation of a passage. Nearby vectors can retrieve a relevant passage even if it uses different words. A citation identifies which passage was used. Readers still need to check whether it supports the claim.

## Start Luma 2.0 locally

Use PowerShell from the repository root. Both paths need Docker Engine with Linux containers and Compose v2. The native development path also needs JDK 25 and Node.js with npm (tested with 26.15.0). On Unix install `unzip` for the pinned Maven ZIP, then use `npm` and `sh ./mvnw`. On Windows use the PowerShell commands below. The wrapper downloads Maven 3.9.11 on first use.

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

Set a unique `DB_PASSWORD` in the root `.env` before continuing. Keep it private. Choose one startup path.

### Docker setup

```powershell
docker compose config --quiet
docker compose --profile app up -d --build --wait --wait-timeout 240
docker compose ps
curl.exe -fsS http://localhost:8080/api/v1/health
```

Open [Luma in Docker](http://localhost:8080). This is a development stack with Mailpit. Stop it with `docker compose --profile app down` to retain the data volumes. See [deployment evidence and release gates](DEPLOYMENT.md) before attempting production. The full container startup still needs verification on a Docker host.

### Native development with containerized dependencies

Start the database and mail catcher, then the API in terminal one. Flyway applies migrations automatically.

```powershell
docker compose up -d --wait db mailpit
Set-Location backend
.\mvnw.cmd spring-boot:run
```

In terminal two, from the root, run the frontend.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run dev
```

Open [Luma](http://localhost:5173) and check [API readiness through Vite](http://localhost:5173/api/v1/health). Register with a test address and open [Mailpit](http://localhost:8025) to follow the verification link. Use the same browser hostname throughout. Stop the two processes with Ctrl+C, then run `docker compose down` at the root.

### Environment variables

[.env.example](.env.example) contains development defaults. [Setup and troubleshooting](docs/setup.md) explains precedence and port changes. Production uses [separate configuration and mounted secrets](DEPLOYMENT.md#2-configure-secrets-and-providers). Never place credentials in a `VITE_` variable.

| Settings | Use |
| --- | --- |
| `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_PORT` | Default database and user are `luma` on port 5432. An existing volume keeps its original password. |
| `SERVER_PORT`, `API_PROXY_TARGET`, `APP_ORIGIN`, `CORS_ALLOWED_ORIGINS` | Native Spring uses 8081. Vite proxies `/api`. The development browser origin is `http://localhost:5173`. |
| `SMTP_HOST`, `SMTP_PORT`, `MAIL_FROM`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Local SMTP uses Mailpit on 1025. Both Google values are optional as a pair. [Auth guide](docs/authentication.md) |
| `OPEN_LIBRARY_CONTACT`, `CATALOG_REQUEST_TIMEOUT`, `CATALOG_CACHE_TTL` | Optional operator contact, 8-second request deadline and 20-minute cache lifetime. |
| `DOCUMENT_DIRECTORY`, `DOCUMENT_MAX_BYTES`, `DOCUMENT_CHUNK_SIZE`, `DOCUMENT_CHUNK_OVERLAP` | Local private storage, 10 MiB ceiling, 1,200 characters per chunk and 150 overlap. Production needs `DOCUMENT_BUCKET` and `DOCUMENT_REGION`. |
| `AI_ENABLED`, `AI_CHAT_*`, `AI_EMBEDDING_*`, `EMBEDDING_MODEL`, `EMBEDDING_DIMENSIONS` | Follow [local model setup](docs/research.md#local-cpu-option) before enabling. Set the provider model name, stable vector model identity and actual vector width. |
| `AI_DAILY_QUESTIONS`, `AI_DAILY_CHUNKS`, `AI_GLOBAL_DAILY_QUESTIONS`, `AI_GLOBAL_DAILY_CHUNKS` | Per-reader and deployment-wide operation limits. Also configure provider billing limits. |

## API reference

With native Spring running, inspect [Swagger UI](http://localhost:8081/swagger-ui/index.html) or the [OpenAPI JSON](http://localhost:8081/v3/api-docs). Both are disabled in production. Example paths below use the `/api/v1` prefix.

| Operation | Representative routes |
| --- | --- |
| Public discovery | `GET /books?q=Dune&field=title`, `GET /books/{id}`, `GET /suggestions` |
| Session and account | `GET /auth/session`, `POST /auth/register`, `POST /auth/verify`, `POST /auth/login`, `POST /auth/logout`, `PATCH /me` |
| Reading | `GET /me/library`, `PUT /me/library/{key}`, `POST /me/library/shelves`, `GET /me/analytics`, `PUT /me/analytics/goals` |
| Personalization | `GET /me/recommendations`, `POST /me/recommendations/dismiss` |
| Private sources | `POST /me/documents` (multipart file, rights, optional folder), `GET /me/documents/{id}/chunks`, `DELETE /me/documents/{id}?version=…` |
| Research | `POST /me/research/ask` (newline-delimited JSON stream), `GET /me/research/conversations/{id}` |

Use the document’s current version for deletion. Library pages start at zero, catalog pages at one. Retain the session cookie. Fetch `GET /api/v1/auth/csrf` and send the returned token as `X-CSRF-TOKEN` on writes. Refresh it after session changes. [Authentication](docs/authentication.md) describes error codes and [research](docs/research.md) explains stream events.

## Testing

From a clean checkout with Docker running, install frontend packages and run the standard checks. Tests use isolated data and provider doubles. The live model evaluation is opt-in.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run format:check
npm.cmd --prefix frontend run lint
npm.cmd --prefix frontend run coverage
npm.cmd --prefix frontend run build
Set-Location backend
.\mvnw.cmd -B -ntp spotless:check -Pjunit5 test
.\mvnw.cmd -B -ntp -Pcoverage clean verify
```

[Testing guide](TESTING.md) covers Playwright, axe, migration validation, native PostgreSQL, coverage reports and known gaps.

## Measured results

The [Phase 11 repeat benchmark](PERFORMANCE.md#repeat-comparison) used one synthetic reader with 1,200 works, four workers and a mocked catalog. Lower is better for latency. These local observations do not establish production capacity.

| Workload | Baseline | Optimized |
| --- | ---: | ---: |
| Library page 10, mean | 387.26 ms | 100.32 ms |
| Library page 10, p95 | 572.71 ms | 149.40 ms |
| Library page 10, requests/s | 10.08 | 36.17 |
| Library page 0, p95 | 110.04 ms | 132.07 ms |
| Analytics, p95 | 163.75 ms | 169.40 ms |

The deeper page benefited most. The first page and analytics had slower tail latency in this run. The [local model evaluation](AI-EVALUATION.md) found the gold passage in the top two for 4/4 answerable questions. Both unsupported questions produced abstentions. Mean server-side time was 1,815.5 ms across six questions. The same examples informed tuning, so this is a regression check.

## Engineering challenges and trade-offs

- **Private retrieval.** Filter by reader, selected documents and embedding model before ranking. Exact cosine search is straightforward to inspect, but its cost grows with the eligible passage count.
- **Trustworthy citations.** Checking a claim before showing it adds latency. It also lets the service withhold unsupported references. Lexical overlap can still accept a misleading answer.
- **Keeping a small deployment operable.** A modular monolith shares transactions and avoids a separate queue service. Sessions and rate limits live in one process, so restarts log users out and horizontal scaling needs more work.

## Limitations and roadmap

The old Java and Netlify prototypes remain separate. External metadata can be incomplete. Recommendations have a limited candidate pool. There is no built-in OCR or verified public deployment. Some lazy-loaded routes can show a generic browser tab title. See the [review findings](AUDIT.md) and [roadmap](ROADMAP.md) for open work.

1. Verify Linux container startup, restore a backup in staging and exercise rollback before cutover.
2. Expand browser coverage and evaluate retrieval on unseen multi-page documents, comparisons and adversarial inputs.
3. Measure larger libraries and vector collections before adding shared caches, extra workers or approximate vector indexes.

[Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Progress](DEVELOPMENT.md) · [Portfolio review and original audit](AUDIT.md)
