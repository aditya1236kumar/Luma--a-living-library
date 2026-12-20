# Luma — A Living Library

Luma is a digital library with live [Open Library discovery](docs/discovery.md) and a separate collection of 20 handpicked books. Search titles, authors, subjects or ISBNs. Filter by genre, language or first publication year. Save a work to your library and track your reading as a guest or through a verified account. Signed-in readers can [upload and organize private PDFs and TXT files](docs/ingestion.md) and preview extracted passages. With [model providers configured](docs/research.md), use [Ask Luma](http://localhost:5173/ask) to ask questions about your own documents, inspect cited pages, compare sources and generate study questions. [Local RAG measurements](docs/evaluation.md) cover a small development dataset.

Signed-in readers can [manage a personal library](docs/library.md), track pages, dates and sessions, and keep private notes, bookmarks, ratings and reviews. Guest shelves stay in the browser.

Signed-in readers can open [Recommendations](http://localhost:5173/recommendations) from Explore or the reader menu. Choose genres and authors, see why each book appears, dismiss titles or reset personalization without clearing the library. See the [ranking algorithm, privacy controls and evaluation](docs/recommendations.md).

Open the [reading dashboard](http://localhost:5173/dashboard) after signing in. Track minutes, pages, books and streaks, set daily, monthly and annual goals, and inspect your activity calendar. [Reading analytics](docs/analytics.md) explains the measurements, date boundaries and achievements.

See [Performance and reliability](PERFORMANCE.md) for the local benchmark results, reproduction commands, cache behavior, queue limits and operational checks.

## Try the frontend

From the root, use Node 26.15.0 and npm to run the interface independently.

```powershell
npm --prefix frontend ci
npm --prefix frontend run dev
```

Open [Luma](http://localhost:5173). Choose a book and use its bookmark to set a shelf or progress. The reader menu opens the dashboard, profile and settings. The [curated collection](http://localhost:5173/collection) and its covers ship with the frontend. Live search, Open Library work details, accounts and the service check require Spring. See the [design guide](docs/design.md) for component conventions, book sources and illustration credits.

## Start Luma 2.0 locally

Use JDK 25, Node.js 26.15.0 with npm, Docker Engine with Linux containers and Docker Compose v2 or later. The Maven Wrapper downloads Maven 3.9.11 on first use. Run commands from the repository root in PowerShell.

1. Create a local configuration file once. Keep an existing file if you already have one.

   ```powershell
   Copy-Item .env.example .env
   notepad .env
   ```

   Set `DB_PASSWORD` to a unique local value. A random hexadecimal string works consistently across Compose and Spring's properties parser. For example, generate one locally with `node -p "require('node:crypto').randomBytes(24).toString('hex')"`. Save it without quotes. Keep secrets out of `VITE_` variables, which the browser can read.

2. Start the database, verify the backend and run it in the first terminal.

   ```powershell
   docker compose up -d --wait db mailpit
   Set-Location backend
   .\mvnw.cmd clean verify
   .\mvnw.cmd spring-boot:run
   ```

   Tests start a separate PostgreSQL instance through Testcontainers. The application uses the Compose database. On startup Flyway enables pgvector and creates the [database schema](DATABASE.md). Wait for the Spring startup message. On macOS or Linux use `cp .env.example .env`, edit the password, then use `cd backend` and `./mvnw` in place of the Windows commands.

3. In a second terminal at the repository root, start the frontend.

   ```powershell
   npm --prefix frontend ci
   npm --prefix frontend run dev
   ```

4. Open [Settings](http://localhost:5173/settings). The status panel should say **Library connected**. Run this from a third terminal to verify the same path through Vite.

   ```powershell
   Invoke-RestMethod http://localhost:5173/api/v1/health
   docker compose exec db psql -U luma -d luma -c '\dx vector'
   ```

   Expect `UP` and a pgvector extension version. Substitute your own user and database if you changed the defaults. Use Ctrl+C in each app terminal, then `docker compose stop db mailpit`. Data persists in a named volume.

5. [Register](http://localhost:5173/register) with a test address and follow the verification link in [Mailpit](http://localhost:8025). This local inbox captures email on your computer. See [Authentication](docs/authentication.md) for real SMTP, Google OAuth, session security and ADMIN setup.

6. Try [a title search](http://localhost:5173/explore?field=title&q=Fantastic+Mr+Fox) and open a work. For regular traffic configure `OPEN_LIBRARY_CONTACT` with an operator email. See [provider limits and troubleshooting](docs/discovery.md).

## Workspace

| Location | Purpose |
| --- | --- |
| [frontend](frontend/) | React, TypeScript, Vite, Tailwind CSS, React Router, TanStack Query, ESLint, Prettier and Vitest |
| [backend](backend/) | Java 25, Maven Wrapper, Spring Boot MVC, Validation, JPA, Flyway, Actuator, springdoc and PostgreSQL |
| [docker-compose.yml](docker-compose.yml) | Local PostgreSQL 17 with pgvector, loopback port and persistent storage |
| [infrastructure](infrastructure/) | CI smoke check for web proxy, database outage and recovery |
| [.github/workflows](.github/workflows/) | Clean builds, tests, dependency comparison and service checks |
| [docs](docs/setup.md) | Profiles, configuration, production build, test commands and troubleshooting |
| [DATABASE.md](DATABASE.md) | Entity diagram, migration checks, optional seed, pgvector configuration and performance |
| [DEVELOPMENT.md](DEVELOPMENT.md) | Completed work, validation and limitations |

See [the Phase 0 audit](AUDIT.md) for the legacy architecture, [the design](ARCHITECTURE.md) for the proposed system and [the roadmap](ROADMAP.md) for acceptance criteria.

## Service endpoints

| Development URL | Purpose |
| --- | --- |
| [Frontend](http://localhost:5173) | Discovery, local library and reading dashboard. Settings shows a service check every 30 seconds and a manual retry. |
| [Readiness](http://localhost:8081/api/v1/health) | HTTP 200 with `{"status":"UP"}` or 503 with `{"status":"DOWN"}` |
| [Liveness](http://localhost:8081/actuator/health/liveness) | Process health, independent of PostgreSQL |
| [Swagger UI](http://localhost:8081/swagger-ui/index.html) · [OpenAPI JSON](http://localhost:8081/v3/api-docs) | Generated API documentation in development |

## Original Luma

Start the original JDK-only server in its own terminal from the root.

```powershell
java src/Main.java
```

Open [the original library](http://localhost:8080). To link it from the preview, set `VITE_LEGACY_URL=http://localhost:8080` in `.env` and restart Vite.

The original `GET /api/search?q=…` and `GET /api/ask?q=…` call Open Library. These legacy adapters report provider totals when available, return empty results for genuine misses and report failures separately. Ask presents catalog suggestions. It does not perform RAG. The separate Netlify setup still serves `public/` and `netlify/functions/` using the root npm files. Running Vite does not deploy or replace that site.
