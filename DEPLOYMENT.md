# Deploying Luma 2.0

## Scope and release gates

This is a single Linux host design for a small library. No infrastructure was purchased and no images or releases were published. Preserve the legacy Netlify configuration until staging passes the production checks below. The repository provides no verified public Luma 2.0 demo URL. An outage of this host affects the entire service. Deploy one API instance because HTTP sessions and rate limits are process-local. Restarts require signing in again.

```mermaid
flowchart LR
  Browser -->|80 redirects to 443| Web[Caddy and React]
  Web -->|private /api| API[Spring Boot on Java 25]
  API -->|private network| DB[(PostgreSQL 17 and pgvector)]
  API -->|TLS| Storage[Private S3 compatible storage]
  API -->|TLS| Providers[SMTP, catalog, optional OAuth and AI]
  DB -->|pg_dump and age| Backups[Independent offsite backup]
```

- [Local Compose](docker-compose.yml) keeps the existing database and Mailpit workflow. Its optional `app` profile adds built images with a development API. Never expose this profile publicly.
- [Production Compose](compose.production.yml) exposes only ports 80 and 443. [Caddy](frontend/caddy/Caddyfile.prod) terminates TLS, redirects HTTP to the public HTTPS port, serves the React history fallback and streams API responses. [Shared routes](frontend/caddy/routes.caddy) keep Actuator private. Content-hashed assets can be cached for a year. HTML is revalidated.
- [Web](frontend/Dockerfile) and [API](backend/Dockerfile) use separate build and runtime stages, pinned image digests and UID 10001. PostgreSQL runs as its bundled postgres user. The API has a read-only root, bounded temporary storage, a 1.5 GiB memory limit and a 55% JVM heap ceiling to leave room for native allocations and PDF extraction. Check under realistic load before resizing.
- Store Compose data, Caddy state and certificates on persistent volumes. Use a private bucket for production documents. Only the API and database join the internal database network. The API still has outbound access. This design assumes a trusted host and internal bridge. For an external database, require hostname-verified TLS.

## Release checklist for reviewers

Use [the local Docker path](README.md#docker-setup) for development. Production uses [compose.production.yml](compose.production.yml) and a separate environment. The [workflow](.github/workflows/ci.yml) validates changes. It does not publish a release. Record the tested commit, image digests, migration version, date of the latest successful restore and outcome of the HTTPS checks before approving a cutover.

## Local release evidence

On 21 December 2026, the Java 25 production JAR built and 70 backend tests passed on native PostgreSQL 17 with pgvector. Three opt-ins were skipped. Flyway validated V1 through V13. The clean Vite production build, ESLint, Prettier and 47 Vitest tests passed. Docker Compose 5.8.1 accepted the local and production manifests. Caddy 2.11.9 validated both site configurations. The local Compose startup attempt failed because the Windows Docker Engine pipe was absent.

A separate loopback rehearsal used the packaged Spring prod profile, test-only file credentials and the built site behind Caddy with a temporary local CA. A client trusting that CA verified HTTPS, the HTTP redirect, HSTS, SPA fallback, API readiness, restricted Actuator access, a Secure HttpOnly session cookie and rejection of an untrusted origin. This did not exercise Linux file permissions, container startup, public ACME, real paid providers, offsite backup or restoration. Test database cleanup requests retried while synthetic object storage was unavailable even though database readiness was UP. Confirm an upload, download and deletion against the staging bucket and inspect the document_file_deletions queue before cutover. Hosted CI and Trivy results are pending.

## Local rehearsal

Use Docker Engine with Linux containers and current Compose v2 or later. Run these PowerShell commands from the repository root. Keep any existing `.env`. If absent, create a local-only file and use a generated password. On an existing database volume use the password originally configured.

```powershell
if (!(Test-Path .env)) {
  Copy-Item .env.example .env
  $password = node -p "require('node:crypto').randomBytes(32).toString('hex')"
  (Get-Content .env) -replace '^DB_PASSWORD=$', "DB_PASSWORD=$password" | Set-Content .env -Encoding ascii
}
docker compose --profile app config -q
docker compose --profile app up -d --build --wait --wait-timeout 240
docker compose --profile app ps
Invoke-RestMethod http://localhost:8080/api/v1/health
docker compose --profile app logs --tail 60 api web
```

Open [Luma](http://localhost:8080/library) and [Mailpit](http://localhost:8025). The browser origin must be `localhost`. Verify registration and a TXT upload. Restart the API, sign in again and confirm the document persists. Use `docker compose --profile app down` to stop without deleting data. The database and document volumes survive. Use a dedicated project name and free host ports for isolated rehearsals. Never use `down -v` on retained data.

## CI and image release

[GitHub Actions](.github/workflows/ci.yml) runs strict TypeScript, ESLint, Prettier, Vitest coverage, the Vite build, npm audit, Spotless, standalone JUnit 5 and the full Spring suite using Testcontainers. Maven verifies Flyway and the dependency lock. The browser harness uses isolated fixtures. A database outage check exercises readiness. [The release check](infrastructure/release-check.sh) builds both production images, uses loopback HTTPS and disposable credentials, checks non-root users, secure cookies, SPA routing, the API and Actuator boundary, restores a dump into a second database and restarts the API. Its cleanup destroys only that CI project's disposable volumes.

Trivy scans saved runtime images including packaged Java dependencies, failing on fixable high and critical findings. npm audit fails at high severity. Review scanner logs and findings without fixes. No deployment job, registry login or publishing permission is configured. Require a green run for the exact release, review configuration and run recovery before switching DNS. The [test guide](TESTING.md) covers native alternatives and limitations.

### 1. Prepare a staging host

Use a dedicated Linux VM with at least 4 GiB of memory for the initial rehearsal. Prefer building on a separate machine of the same CPU architecture. Install Docker Engine, Compose, Bash, curl, jq, age and rclone. Restrict SSH to operators. Expose only TCP 80 and 443 to users. Verify Docker's published ports at the network firewall. Keep the Docker socket private. Use an encrypted disk and monitor free space.

Use a separate staging domain, database, buckets and provider accounts. Set its DNS A record to the host. Add AAAA only if IPv6 is served. Caddy needs the public hostname and inbound challenge traffic for [automatic HTTPS](https://caddyserver.com/docs/automatic-https). Do not direct public DNS at a laptop. Review TLS on staging before production. HSTS lasts one year for the configured hostname.

### 2. Configure secrets and providers

Use a clean reviewed release checkout as the working directory. The following Linux commands are for a **new installation only**. They refuse to overwrite an existing configuration. Run as the host operator with appropriate permissions.

```bash
set -eu
test ! -e /etc/luma
umask 077
install -d -m 700 /etc/luma /etc/luma/secrets
cp infrastructure/production.env.example /etc/luma/production.env
cp infrastructure/credentials.properties.example /etc/luma/secrets/credentials.properties
printf '%s' "$(openssl rand -hex 32)" > /etc/luma/secrets/db_admin
printf '%s' "$(openssl rand -hex 32)" > /etc/luma/secrets/DB_PASSWORD
touch /etc/luma/secrets/aws
```

Fill [production.env](infrastructure/production.env.example) without secrets. Set `RELEASE` to the immutable Git SHA of the reviewed tree, `LUMA_DOMAIN` to a bare hostname, and `SECRETS_DIR` to the absolute secret directory. Set the actual SMTP sender, username and host, private bucket, region and optional S3 HTTPS endpoint. Configure path style if required. Keep `AI_ENABLED=false` initially.

| Mounted file | Consumers and contents |
| --- | --- |
| `db_admin` | PostgreSQL bootstrap administrator only. |
| `DB_PASSWORD` | Separate random password for `luma_app`. [Initialization](infrastructure/postgres/init.sh) creates the login and vector extension on an empty volume. The app role can migrate the public schema but lacks superuser rights. |
| `credentials.properties` | Spring reads [these keys](infrastructure/credentials.properties.example). Set the SMTP password, optional Google client secret and optional AI credentials. Use Java properties escaping, especially for backslashes. |
| `aws` | AWS shared credentials file with `[default]`, `aws_access_key_id` and `aws_secret_access_key`. Restrict the identity to GetObject, PutObject and DeleteObject under `documents/*` in the private bucket. Disable anonymous access. Use a separate backup identity. |

Linux [file-backed Compose secrets](https://docs.docker.com/compose/how-tos/use-secrets/) are mounts. The parent directory stays mode 0700. Set the four secret files to mode 0444 inside that directory so the isolated non-root processes can read their granted mounts. On a shared host use ACLs or an external secret manager. Avoid logging resolved configuration. Never put secrets in Docker build arguments, Git, client bundles, chat prompts or `VITE_*` variables.

Use SMTP with verified STARTTLS on port 587. Verify the sender domain and test delivery and password reset. For Google, configure both ID and secret and register `https://YOUR_DOMAIN/api/login/oauth2/code/google`. The production profile derives allowed CORS origins and mail links from the same HTTPS `APP_ORIGIN`. Requests use Secure, HttpOnly, SameSite=Lax `__Host-LUMA_SESSION` cookies and CSRF protection. Caddy is the only permitted HTTP ingress. It discards untrusted forwarding headers and supplies client information for rate limits. Never expose the API port when forwarding support is enabled. Review [authentication](docs/authentication.md) and [document storage](docs/ingestion.md).

### 3. Build, start and validate

Use the same Compose project name, release directory and env file for every operation. Build from the reviewed tree. For a separate build machine, transfer images using `docker image save` and `docker image load` over an approved private channel, verify the SHA-256 checksum and compare image IDs. Do not rebuild an old release tag. Keep the previous pair available locally.

```bash
chmod 0444 /etc/luma/secrets/{DB_PASSWORD,db_admin,credentials.properties,aws}
dc() { docker compose --env-file /etc/luma/production.env -f compose.production.yml "$@"; }
dc config -q
dc build
dc up -d --no-build --wait --wait-timeout 240
dc ps
dc logs --tail 60 api web
dc images
host=$(sed -n 's/^LUMA_DOMAIN=//p' /etc/luma/production.env)
curl -fsS "https://$host/api/v1/health" | jq -e '.status == "UP"'
curl -sSI "http://$host/library"
curl -fsS "https://$host/library" | grep 'id="root"'
dc exec -T db psql -U postgres -d luma -c 'SELECT version,success FROM flyway_schema_history ORDER BY installed_rank'
```

Skip `dc build` if using the transferred pair. Require all services healthy, a valid public certificate, a 308 redirect to the correct host, the SPA on deep links, and migrations through V13. Test a disposable staging account, email verification, search, progress after login, upload and deletion. Test the Google callback if enabled. Inspect document permissions. Only enable AI after the spend controls below. Obtain approval before any live cutover.

## Monitoring and maintenance

- `/api/v1/health` is a public readiness summary including PostgreSQL. Probe it over HTTPS externally every minute. Check `/actuator/health/liveness` and `/actuator/health/readiness` on the private API network. The web health check verifies the built index independently. SMTP, object storage and model liveness require separate synthetic checks. An unhealthy Docker status alone does not restart a still-running process.
- Spring emits ECS JSON with trace IDs for handled failures. Use `dc logs --since 15m api` and retain logs with redaction and restricted access. Docker's local driver rotates at five files of 10 MB per service. Caddy access logs are off to keep OAuth codes and search terms out of request logs.
- Actuator exposes only health and metrics internally. The API requires an authenticated administrator for `/actuator/metrics`. Use an operator-only private path with a valid admin session. Monitor `http.server.requests`, `jvm.memory.used`, Hikari connections, `cache.gets` and catalog rejections. No public dashboard or alert service is installed. Alert on repeated failed readiness, elevated 5xx rates, disk above 80%, rising queue age and missing backups.
- [Graceful shutdown](https://docs.spring.io/spring-boot/reference/web/graceful-shutdown.html) uses 45 seconds per Spring lifecycle phase and a 30-second scheduled-work wait. Compose allows 120 seconds for the API and 60 seconds for Caddy. Drain traffic and wait for uploads and active model requests before stopping. Long requests can still be interrupted. Check history before retrying.
- Review pinned images and dependency updates monthly and on security advisories. Rebuild with reviewed digests, run CI and test restore on the new version. PostgreSQL major upgrades require a separate upgrade rehearsal. Changing the image tag alone cannot upgrade its data directory.
- Rotate credentials by replacing the files and recreating affected services. Changing an initialization password file will not change a persistent PostgreSQL role. During maintenance run `dc exec db psql -U postgres -d luma`, use `\password luma_app` to set the matching new password, then recreate the API. Revoke old provider keys after the new credentials pass a check.

## AI spend controls

Production defaults to disabled. Review data processing terms and obtain approval before sending private text to a provider. Configure both OpenAI-compatible HTTPS endpoints with their API paths, model IDs and secrets. Set `EMBEDDING_MODEL` to a versioned key and `EMBEDDING_DIMENSIONS` to the provider's actual output size. Changing embeddings can reindex the full collection.

[Reservation code](backend/src/main/java/com/luma/ai/UsageLedger.java) charges one shared unit in the same transaction as the per-reader reservation **before** provider access. [V13](backend/src/main/resources/db/migration/V13__daily_ai_budget.sql) keeps separate ASK and INDEX counters per UTC day without reader IDs. The database serializes concurrent updates. Failures consume their reservation, and deleting accounts cannot recover spent units. A rejected reservation cannot reach the model. The migration seeds today's counts from existing usage.

| Daily limits | Reader | Whole production installation |
| --- | ---: | ---: |
| Questions | 10 | 50 |
| Indexed chunks | 100 | 500 |

Question embedding is part of ASK. INDEX covers document chunks. These limits are shared only by processes using the same database. Zero in a global setting blocks new reservations for that operation. Config changes require recreating the API. Requests are also limited to 6,000 context characters and 512 output tokens with no model retries. Provider input tokens depend on prompts, history and tokenization. These are request limits, not a currency guarantee. Use dedicated provider projects, disable automatic top-ups, set provider-enforced maximum spend or prepaid credit where available and alert at 50%, 80% and 95%. If no hard ceiling is available, leave paid AI off until financial exposure is accepted. Budget alerts alone can lag.

```bash
dc exec -T db psql -U postgres -d luma -c "SELECT * FROM ai_daily_budget ORDER BY usage_day DESC LIMIT 14"
```

For an emergency stop, set `AI_ENABLED=false` in the production env file, run `dc up -d --no-deps --no-build --force-recreate api` and revoke the provider keys if necessary. After a database restore keep AI off until the day's counters have been reconciled with the provider, or wait until the next UTC day. Provider usage is authoritative for billing.

## Backup and recovery

A database volume is not a backup. Target a 24-hour maximum loss window for a small deployment with nightly backups. This target depends on successful jobs and object retention. Recovery time has not been measured. For tighter requirements choose point-in-time recovery and compatible object snapshots.

1. Generate an age key pair on a separate recovery machine. Keep the private key offline with a second protected copy. Install only the public recipient on the server. Configure an rclone remote with write and verification access to a dedicated, encrypted backup location outside the application host. Enable immutable retention there. Give the API no backup access.
2. Set `AGE_RECIPIENT` and `BACKUP_REMOTE` (for example `vault:luma-backups/postgres`) in a protected operator environment file. Install [backup.sh](infrastructure/backup.sh) with the release tree. It pipes a [custom PostgreSQL dump](https://www.postgresql.org/docs/17/app-pgdump.html) into age, uploads it, then [checks encrypted bytes](https://rclone.org/commands/rclone_check/) by downloading the new object. Run once manually. Verify exit status and remote object timestamp. Example cron entry for the operator, with a separate failure alert and a monitored daily success heartbeat.

```cron
15 2 * * * /bin/bash -ec 'set -a; source /etc/luma/backup.env; exec flock -n /var/lock/luma-backup bash /opt/luma/current/infrastructure/backup.sh'
```

3. Keep at least 14 daily and four weekly recovery points according to your privacy policy. Configure independent object versioning or immutable dated copies of `documents/`. Retain versions long enough to recover objects referenced by every retained database dump. For a coordinated snapshot stop web and API writes, save the object manifest and private backup copy, dump PostgreSQL and restart. The database script alone does not back up objects, certificates, configuration or keys. Back those up separately. Preserve a deletion ledger and honor retention requirements during recovery.
4. Rehearse monthly and before migrations on a **fresh isolated** stack. Use the same PostgreSQL major version and compatible pgvector extension. Start only its database with new secrets. Restore to a new empty database owned by `luma_app` with vector already enabled. Never restore directly over the live database. Run the following with `dc` pointed at the recovery project, on a protected recovery host:

```bash
set -euo pipefail
dc up -d --wait db
dc exec -T db createdb -U postgres -O luma_app recovered
dc exec -T db psql -U postgres -d recovered -v ON_ERROR_STOP=1 -c 'CREATE EXTENSION vector'
age -d -i /secure/recovery.agekey /secure/selected.dump.age |
  dc exec -T db pg_restore --exit-on-error --single-transaction --no-owner --no-acl --no-comments -U luma_app -d recovered
dc exec -T db psql -U postgres -d recovered -c 'SELECT version,success FROM flyway_schema_history ORDER BY installed_rank'
```

5. Restore matching objects into a separate private bucket. In the isolated deployment copy set `DB_URL` in the Compose API environment to `jdbc:postgresql://db:5432/recovered`. Keep AI, outbound mail and background processing off during reconciliation (set `LUMA_DOCUMENTS_WORKER=false` and `LUMA_RESEARCH_WORKER=false`). Validate Flyway, counts, sample document checksums, ownership, login, shelf updates and citations. Reapply later deletions before opening traffic. Record recovery time and differences. Only switch traffic after approval.

## Rollback

Before each release save the last image IDs and tags, configuration and a verified recovery point. Drain writes. Check whether the previous application supports the new schema. V13 is additive but an older application bypasses the global AI budget, so disable AI before reverting. For compatible schemas restore the previous release files and `RELEASE` value, then run `dc up -d --no-build --wait --wait-timeout 240 api web`. Verify readiness, session login, private documents and the previous image IDs. Keep logs and failed images for diagnosis. For incompatible changes leave writes paused, recover into an isolated database and bucket, reconcile intervening writes, then switch both together. Never edit applied migrations, run Flyway clean, or delete production volumes as a rollback.

## Hosting and cost estimate

Planning figures in USD for a 30-day month, checked 21 December 2026. These are scenarios, not bills. Exclude taxes, domain registration, paid SMTP, extra backup copies, excess requests and data transfer. Check regional and account pricing before committing.

| Service | Small deployment | Alternative and tradeoff |
| --- | --- | --- |
| React, Spring and PostgreSQL with pgvector | One [DigitalOcean Basic Droplet](https://www.digitalocean.com/pricing/droplets), 2 vCPU and 4 GiB, $24/month. Includes Caddy and the private database on the same VM. | Use a dedicated database for independent failure recovery. [Managed PostgreSQL](https://www.digitalocean.com/pricing/managed-databases) starts near $15.15/month for 1 GiB with [vector support](https://docs.digitalocean.com/products/vector-databases/postgresql/). Verify storage, connections and extension permissions. Replace the Compose DB service, dependency, connection settings and local dump procedure before using it. |
| Static frontend | Included on the VM | [Netlify](https://www.netlify.com/pricing/) offers Free and $9 Personal plans subject to account credits. Spring and PostgreSQL still need hosting. |
| Document and backup storage | [Cloudflare R2 Standard](https://developers.cloudflare.com/r2/pricing/) includes 10 GB-month of free storage. Budget about $0.15 for the next 10 GB at $0.015/GB-month or $0.19 at the announced $0.0185 rate. | Check the 2027 pricing transition, operation limits and backup retention. Verify S3 compatibility in staging. For stronger isolation keep backups with a second provider. |
| Redis | $0, omitted. Existing public metadata caching is process-local. | [Upstash](https://upstash.com/pricing/redis) lists $0.20 per 100K commands, roughly $2 for a million commands before storage and transfer. Consider only after measuring a shared-cache need. |
| AI | $0 in the default configuration. A separately hosted local model has compute costs. | For a price comparison only, [GPT-5.4 mini](https://developers.openai.com/api/docs/models/gpt-5.4-mini) lists $0.75 input and $4.50 output per million tokens. [text-embedding-3-small](https://developers.openai.com/api/docs/models/text-embedding-3-small) lists $0.02 per million input tokens. Verify streaming, model parameters, dimensions, privacy and availability before selecting a provider. |

At 1,500 questions with 3,000 input and 512 output tokens each, and 15,000 chunks of 400 tokens plus 150 embedding tokens per question, the illustrative model cost is $3.375 + $3.456 + $0.1245 = **$6.96/month**. Actual token counts vary. With 20 GB total Standard storage, a single VM is roughly **$24.15 to $24.19/month** without paid AI or **about $31.15/month** with that example. Keeping the VM and adding managed PostgreSQL brings the latter to **about $46.30/month** before extras.

## Netlify compatibility

The original [netlify.toml](netlify.toml) still publishes `public/` and legacy functions. Keep its deploy settings and domain unchanged. The new frontend uses relative `/api` requests, session cookies and streaming. Pointing the old site at `frontend/dist` alone would break deep links and API calls. A separate Netlify site would need an SPA fallback after the API rewrite, cookie and OAuth verification and a solution for long requests. [Netlify documents a 26-second proxy timeout](https://docs.netlify.com/manage/routing/redirects/rewrites-proxies/), shorter than Luma's model deadline. The supplied Caddy deployment keeps the site and API together. Test on a separate hostname and preserve the legacy DNS target for an approved rollback.
