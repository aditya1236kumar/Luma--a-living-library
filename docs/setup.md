# Development and operations guide

Follow the [quick start](../README.md) first. The Windows commands below assume the repository root unless otherwise stated. On Unix use `sh ./mvnw` from `backend/` and set environment variables with `export`.

For private upload limits, local storage paths and the production S3 bucket, see [document configuration](ingestion.md#storage-and-deletion).

## Maven on Unix and Windows

The wrapper pins the Maven ZIP checksum. Ensure `command -v unzip` succeeds before the first `sh ./mvnw` invocation on Unix. If `unzip` is missing, the shell wrapper switches to a tar archive and the ZIP checksum check fails. Install `unzip` and retry. On Windows use `.\mvnw.cmd` from PowerShell. Keep verification enabled. Investigate the source and integrity of the download if the ZIP still fails validation.

## Configuration

Compose, Vite and Spring's development profile share the root `.env`. Use one unquoted `NAME=value` per line, without shell expansions. If a value contains characters interpreted by Compose or Java properties, supply it via the process environment instead. Restart the affected service after changes. Never commit the file.

| Variable | Development value | Meaning |
| --- | --- | --- |
| `DB_NAME`, `DB_USER` | `luma` | Database and role initialized on first volume creation |
| `DB_PASSWORD` | Required | Use a unique value. Changing this file does not rotate a password in an existing volume. |
| `DB_HOST`, `DB_PORT` | `127.0.0.1`, `5432` | Host connection from Java. Compose exposes the host port only on loopback. |
| `SERVER_PORT` | `8081` | API port, port 8080 is used by either the prototype or the containerized web server |
| `API_PROXY_TARGET` | `http://127.0.0.1:8081` | Vite's development proxy target for `/api`. Update alongside the server port. |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated exact browser origins, no trailing slash or wildcard. Trusted origins can send cookies and CSRF-protected API writes. Production accepts the configured APP_ORIGIN. |
| `VITE_LEGACY_URL` | Empty | Optional public link to a running original app |
| `SPRING_PROFILES_ACTIVE` | `dev` by default | Set in the process environment before startup. The production profile skips the local configuration file. |
| `DB_URL` | Required in `prod` | Full PostgreSQL JDBC URL with the deployment's TLS settings |

Set `EMBEDDING_MODEL` and `EMBEDDING_DIMENSIONS` together to configure vector writes. The defaults leave embeddings disabled. Follow [Ask Luma setup](research.md) to opt into model calls. See [database configuration and verification](../DATABASE.md).

Use `docker compose config --quiet` to validate configuration without printing interpolated secrets. Use `docker compose ps` and `docker compose logs --tail 50 db` for startup diagnostics. Docker creates the local role with initialization privileges. For production, provision pgvector in advance with a database administrator and use appropriate migration and application roles. Flyway runs V1–V13. Hibernate validates mappings and never creates tables.

Live search uses server-side outbound HTTPS. See [discovery configuration](discovery.md) for the operator contact, request deadlines, retries, cache lifetime and provider policy. The isolated catalog tests do not require Docker.

## Verify a clean checkout

Start Docker before running Maven. Testcontainers creates a temporary pgvector database for the integration suite. The application and the smoke script use a separate Compose service. Never point integration tests at production.

```powershell
npm --prefix frontend ci
npm --prefix frontend run format:check
npm --prefix frontend run lint
npm --prefix frontend test
npm --prefix frontend run build
Set-Location backend
.\mvnw.cmd -B -ntp clean verify
.\mvnw.cmd -B -ntp dependency:tree "-DoutputFile=dependencies.lock" "-DoutputType=text"
git diff --exit-code -- dependencies.lock
Set-Location ..
```

Use `npm --prefix frontend run format` to apply formatting. The frontend lockfile is consumed by `npm ci`. Keep the legacy root lockfile separate. The Maven Wrapper checks the pinned distribution SHA-256. The parent BOM and explicit springdoc version select Java dependencies. `backend/dependencies.lock` is a resolved tree checked for drift in CI. Maven does not read it to select artifacts. Regenerate it with the command above after intentional dependency updates and review the diff. The PostgreSQL image is pinned by tag and digest.

The CI workflow starts a disposable Compose service and runs [the smoke script](../infrastructure/smoke.sh) after both builds. That script deliberately interrupts its database. To check the same behavior locally when no other clients rely on your development database, use the following sequence with Spring and Vite already running.

```powershell
curl.exe -i http://localhost:5173/api/v1/health
docker compose stop db
curl.exe -i http://localhost:5173/api/v1/health
curl.exe -i http://localhost:8081/actuator/health/liveness
docker compose up -d --wait db
curl.exe -i http://localhost:5173/api/v1/health
```

Readiness should move from 200 UP to 503 DOWN and back to 200 UP. Liveness should stay 200. A 502 means the proxy cannot reach the API. Check the Spring startup log and proxy target. If the first startup fails before Flyway completes, fix the database connection and restart the API. Keep the named volume when stopping services. `docker compose down` removes the local containers and network but retains the named volume.

## API behavior

[Performance measurements](../PERFORMANCE.md) include timeouts, health checks and operational limits. A signed-in administrator can inspect `/actuator/metrics` on the backend origin. Access for ordinary readers is denied.

The React status query requests `GET /api/v1/health` through the Vite proxy. Spring reads the Actuator readiness group, which includes application readiness and the JDBC health contributor. It returns only `status` and prevents caching. The frontend checks both HTTP status and JSON and cancels stale requests. The separate `/actuator/health/liveness` probe prevents a database outage from being mistaken for a dead Java process.

Development exposes [Swagger UI](http://localhost:8081/swagger-ui/index.html) and [OpenAPI JSON](http://localhost:8081/v3/api-docs). Spring MVC errors use `application/problem+json` with `type`, `title`, `status`, `detail`, `code` and a generated `traceId`. Check a 405 with `curl.exe -i -X POST http://localhost:8081/api/v1/health`. Unexpected failures use a generic message with the same ID in the structured error log. Health responses and framework-level CORS rejections have separate formats.

## Production profile and artifacts

The packaging commands produce `frontend/dist/` and `backend/target/luma-api-0.1.0.jar`. Configure the hosting server to route `/api/*` to the JVM before the SPA fallback. The dev proxy does not ship in the built files. The current Netlify config continues to target the original site.

Configure the private document bucket, region and runtime credentials using [production setup](../DEPLOYMENT.md#2-configure-secrets-and-providers), even when AI is disabled. Supply `DB_URL`, `DB_USER`, `DB_PASSWORD`, `APP_ORIGIN`, `MAIL_FROM` and the [SMTP settings](authentication.md#configure-real-mail) through the runtime environment. Run the JAR in a dedicated terminal.

```powershell
$env:SPRING_PROFILES_ACTIVE = 'prod'
java -jar backend/target/luma-api-0.1.0.jar
```

The production profile disables Swagger UI and API docs. Logs use ECS JSON on the console. Health probes are available on the private API. Actuator metrics require an administrator. The [production proxy](../DEPLOYMENT.md) blocks external Actuator access, forwards client identity from the trusted edge and restricts CORS to APP_ORIGIN. Use HTTPS for the production cookie. See [the authentication guide](authentication.md) for sign-in, role grants, trusted proxies and Google configuration.

## Repository conventions

- Frontend screen composition belongs in `pages` and `layouts`. Keep feature UI in `features`, reusable controls in `components`, queries in `hooks` and HTTP code in `services`. Shared types, formatting and art live in `types`, `utils` and `assets`.
- Backend startup is in `com.luma`. Cross-cutting persistence, error and health behavior lives in `common` and HTTP policy in `config`. Feature packages own their entities, repositories and use cases. The recommendations package persists preferences and dismissals. The [frontend ranker](../frontend/src/features/recommendations/rank.ts) scores books.
- The original server, static site and function remain at their existing paths. For the original Java flow use `java src/Main.java`. To exercise the separate Netlify path, install the root dependencies with `npm ci` and run `netlify dev` from the root with the Netlify CLI installed. Do not run the root npm commands in place of the Vite commands.
