# Luma database guide

PostgreSQL stores account identities, [book metadata](docs/discovery.md#saved-works), [private reading records](docs/library.md), document passages, model-specific vectors, conversations, preferences and usage limits. Files live outside PostgreSQL. Guest records stay in the browser. See [account operations](docs/authentication.md) and [document storage](docs/ingestion.md).

The Phase 14 check used a migrated PostgreSQL 17 database with pgvector. Flyway recorded 13 successful versioned migrations. The public schema contained 33 application tables and 39 foreign keys, excluding Flyway history. To compare an installation with this guide, run the following read-only queries after migration.

```sql
SELECT version, description, success
FROM flyway_schema_history
WHERE version IS NOT NULL
ORDER BY installed_rank;

SELECT tablename FROM pg_tables
WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'
ORDER BY tablename;

SELECT confrelid::regclass AS parent_table, conrelid::regclass AS child_table,
       pg_get_constraintdef(oid) AS relationship
FROM pg_constraint
WHERE contype = 'f' AND connamespace = 'public'::regnamespace
ORDER BY 1, 2;
```

## Run and verify

Use JDK 25 and Docker with Linux containers. Follow the [local configuration instructions](README.md#start-luma-20-locally) to create a private `.env` with `DB_PASSWORD`. From the repository root in PowerShell, run the following.

```powershell
docker compose up -d --wait db
Set-Location backend
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

On macOS or Linux install `unzip` and use `cd backend` and `sh ./mvnw`. Stop any Java process running the same packaged JAR before rebuilding it on Windows. Flyway migrates the application database on startup. Hibernate then validates the mappings with `ddl-auto=validate`. Inspect the result from a second terminal at the root. Substitute your own database and role if you changed the defaults.

```powershell
docker compose exec db psql -U luma -d luma -c "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank"
docker compose exec db psql -U luma -d luma -c "SELECT extversion FROM pg_extension WHERE extname = 'vector'"
Invoke-RestMethod http://localhost:8081/api/v1/health
```

Expect successful versions 1 through 10, a vector extension version and health `UP`. Flyway supplies USER and ADMIN plus bibliographic metadata for the 20 curated editions. It creates no reader accounts.

### Optional local fixture

After startup, run [the development seed](backend/dev/seed.sql) against a dedicated development database only. The file lives outside the packaged resources. Fixed identifiers and conflict handling allow repeat runs without resetting progress. The single transaction rolls back on errors.

```powershell
docker compose cp backend/dev/seed.sql db:/tmp/luma-seed.sql
docker compose exec db psql -U luma -d luma -v ON_ERROR_STOP=1 -1 -f /tmp/luma-seed.sql
docker compose exec db psql -U luma -d luma -c "SELECT title, status, percent FROM reading_progress JOIN books ON books.id = book_id JOIN users ON users.id = user_id WHERE email = 'reader@luma.invalid' ORDER BY title"
```

The fixture associates example authors and a category with *Dune* and *The Left Hand of Darkness*, a test reader with no password, one custom shelf and two example progress records. These percentages are synthetic. The seed contains no book passages.

### Integration tests

From `backend/` run `.\mvnw.cmd clean verify`. [DatabaseTestSupport](backend/src/test/java/com/luma/DatabaseTestSupport.java) starts a temporary PostgreSQL 17 container with pgvector 0.8.7 through Testcontainers. Spring receives its JDBC URL and credentials at runtime. Compose is independent of this test run. A missing Docker runtime fails the default suite.

[DatabaseTest](backend/src/test/java/com/luma/DatabaseTest.java) exercises Flyway validation and a second migration pass, the seed, Hibernate reads and writes, SQL constraints, pagination, isolation between readers, stale writes, atomic rollback, ownership and vector dimensions. Tests use transaction rollback, savepoints for rejected SQL and explicit cleanup for the commit test. [FoundationTest](backend/src/test/java/com/luma/FoundationTest.java) runs the service checks against the same schema.

For a **disposable native PostgreSQL instance only**, install the vector extension files on PostgreSQL 17 and set `DB_USER` and `DB_PASSWORD` for a role allowed to migrate its empty `postgres` database. With that instance listening on loopback port 55433, use `.\mvnw.cmd "-Dluma.test.localPort=55433" clean verify` from `backend/`. This explicit override bypasses container startup. It runs migrations and writes test rows. Never use a shared or production instance.

## Schema ownership

[Versioned migrations](backend/src/main/resources/db/migration/) define the constraints and indexes. [Feature packages](backend/src/main/java/com/luma/) contain 25 entities and their Spring Data repositories. Each entity table has a UUID primary key, creation and update times with time zone and a numeric version.

| Version | Scope |
| --- | --- |
| V1 | Existing pgvector bootstrap, unchanged |
| V2 | Timestamp and version trigger function, identity, roles and catalog |
| V3 | Collections, reading activity, feedback, annotations and goals |
| V4 | Private documents, chunks, embedding models, vectors, conversations and messages |
| V5 | Preserve role assignments when renaming READER to USER. Add verification timestamps, Google subjects, session epochs and single-use account tokens |
| V6 | Map curated ISBNs to works, preserving the original development IDs for existing progress |
| V7 | Optional cover IDs and unique Open Library author identifiers for saved works |
| V8 | Extend progress, add reading tags, work bookmarks and a saved layout preference |
| V9 | Owner-scoped checksums, ingestion leases, folder and page metadata, and a durable object deletion queue |
| V10 | Model-specific index jobs, AI usage counters, chat citations, turn metrics and source deletion trigger |
| V11 | Per-reader history switch and author, genre and dismissal records |
| V12 | Optional session page counts, recurring minute and page targets and missing editorial catalog metadata |
| V13 | Shared daily AI reservations by UTC date and operation, independent of account deletion |

For an existing V1 database, back it up and apply V2–V13 in order through Flyway. Keep applied files immutable. Add corrective migrations for changes and test restore before a production rollout. Flyway clean is disabled. Reverting the application leaves the additional tables in place.

[Reading analytics](docs/analytics.md) uses optional `users.daily_minutes` and `users.monthly_pages` for recurring targets and the existing unique `reading_goals(user_id,goal_year)` for annual book challenges. Unknown `reading_sessions.pages_read` values remain null. PostgreSQL merges overlapping session ranges per reader before the calendar splits them at local day boundaries. Achievements are derived from current records.

[Personalization](docs/recommendations.md) uses `users.use_reading_history` and `recommendation_choices`. A case-insensitive unique index handles repeat choices per reader and kind. Updates serialize on the reader row. Account deletion cascades to all choices. Reset clears them and disables history without touching progress. Existing records retain their original catalog metadata. New external imports attach available subjects through `book_categories`.

## Entity relationships

The diagram shows foreign keys and selected columns on the two independent tables. Each relationship connects a parent to zero or more children. Registration tokens have no user until verification. Reset and deletion tokens require an existing user. The `account_tokens` table uses JDBC for atomic consumption, a digest primary key and creation and expiry times. It has no JPA entity. Junction tables carry their own keys and enforce unique combinations of foreign keys. The two links into `conversation_documents` also share the owner's ID.

```mermaid
erDiagram
    document_file_deletions {
        uuid id PK
        varchar storage_key UK
        timestamptz available_at
        integer attempts
    }
    ai_daily_budget {
        date usage_day PK
        varchar operation PK
        integer units
    }
    users |o--o{ account_tokens : requests
    users ||--o{ user_roles : receives
    roles ||--o{ user_roles : grants
    books ||--o{ book_editions : has
    books ||--o{ book_authors : credits
    authors ||--o{ book_authors : contributes
    books ||--o{ book_categories : has
    categories ||--o{ book_categories : classifies
    users ||--o{ bookshelves : owns
    bookshelves ||--o{ bookshelf_items : contains
    books ||--o{ bookshelf_items : appears
    users ||--o{ reading_progress : tracks
    books ||--o{ reading_progress : concerns
    reading_progress ||--o{ reading_sessions : records
    users ||--o{ reviews : writes
    books ||--o{ reviews : receives
    users ||--o{ ratings : gives
    books ||--o{ ratings : receives
    users ||--o{ bookmarks : saves
    book_editions |o--o{ bookmarks : locates
    books |o--o{ bookmarks : locates
    reading_progress ||--o{ reading_tags : labels
    users ||--o{ recommendation_choices : configures
    users ||--o{ notes : writes
    books ||--o{ notes : concerns
    users ||--o{ reading_goals : sets
    users ||--o{ documents : owns
    documents ||--o{ document_chunks : contains
    document_chunks ||--o{ chunk_embeddings : represents
    embedding_models ||--o{ chunk_embeddings : produces
    embedding_models ||--o{ research_jobs : identifies
    documents ||--o{ research_jobs : indexes
    users ||--o{ research_usage : incurs
    chat_messages ||--o{ chat_citations : cites
    document_chunks ||--o{ chat_citations : supports
    users ||--o{ chat_conversations : owns
    chat_conversations ||--o{ chat_messages : contains
    chat_conversations ||--o{ conversation_documents : scopes
    documents ||--o{ conversation_documents : supplies
```

The two independent tables outlive the records that caused the work. The cleanup worker needs the object key after a document disappears. The daily AI budget keeps only the UTC day, operation and units. The composite key gives concurrent reservations a common row to update, and deleting a reader cannot reset service-wide usage. At high request rates that row can become a contention point. Check lock waits before changing the quota design.

## Why these relationships

- **Identity.** Email uniqueness uses `lower(email)`. A role name lives once in `roles`. A unique user and role pair allows a reader to hold several roles. A nullable password hash supports fixtures without credentials. Password accounts require email verification. Google identities use a unique provider subject. Reset increments `session_epoch`, revoking prior sessions.
- **Catalog.** A book represents a work. A provider and external ID are either both absent or both present and jointly unique when supplied. Two authors may share a name. Author imports reuse the provider's ID when available. Imports without a reliable author ID keep separate credits. An ISBN identifies one edition, whose pagination determines bookmark page numbers. The ISBN check validates the shape of a 13-digit ISBN. Importers will also need to validate checksums and resolve duplicate works across providers.
- **Collections.** Several shelves may contain the same work. A shelf name is unique for its owner after trimming spaces and folding case. A work occurs once on a shelf. Removing a shelf removes its memberships and preserves the reader's progress.
- **Reading.** One progress row per reader and work avoids conflicting values on different shelves. `TO_READ` requires 0%, `READING`, `ON_HOLD` and `DROPPED` accept 0–99% and `FINISHED` requires 100%. Sessions reference that row, require positive duration and have unique start times within it. Annual goals store positive targets. Historical completions and rereads would need explicit completion events before reporting goal attainment.
- **Feedback.** A reader can rate a work from 1 to 5 and write one review independently. Notes allow several entries per reader and work. Bookmark pages are positive and unique within a reader and either an edition or a work. A check requires exactly one target. Tags are individual rows unique per progress record ignoring case. The page count is reader supplied and only stored with a current page. A database check enforces the floor of their ratio as the percentage.
- **Documents and chat.** Ordinals order chunks within a document and messages within a conversation. A conversation can reference multiple documents. Two composite foreign keys share `user_id` so linking another reader's document fails even through direct SQL. This deliberate repetition of the owner lets PostgreSQL enforce the invariant.

### Normalization in practice

First normal form keeps authors and categories as individual rows instead of comma-separated lists. For second normal form, credit order describes the pairing of a book and an author. A writer can be first on one title and second on another. For third normal form, the author's name stays in `authors` so a correction needs one update. A session gets its reader and book through progress, and the same source chunk can serve multiple models without copying its text.

### Lifecycle and rights

Deleting a reader cascades to their private records, contributions and role assignments. Deleting progress removes its sessions and tags. The library removal service also deletes the reader’s shelf assignments, feedback, notes and bookmarks for that work. A book with dependent reader references is protected from deletion. Deleting a document removes its chunks, embeddings and conversation links. Deleting a conversation removes messages and links while preserving the documents. File deletion is retried after commit. The V10 trigger deletes linked conversations before removing the document, so excerpts and answers cannot survive source deletion.

The catalog stores metadata only. Documents identify private objects by a unique storage key and record size, processing state and a required rights basis (`OWNED`, `LICENSED` or `PUBLIC_DOMAIN`). Chunks contain up to 16,000 characters each with a positive, ordered page range. These constraints cannot establish permission. Uploaders declare rights before processing. The [ingestion pipeline](docs/ingestion.md) stores SHA-256 digests unique per owner. TTL-based leases and a token gate publication. Work status belongs to the document and chunks inherit ownership through its ID. The independent `document_file_deletions` queue retains only cleanup metadata and the generated storage key after a delete, including user cascades.

## Transactions and concurrency

[ReadingService](backend/src/main/java/com/luma/library/ReadingService.java) commits the session and progress change in one transaction. A duplicate start time rolls back the whole operation. The caller supplies the version it read. The service rejects stale input, and Hibernate's `@Version` predicate also catches a concurrent write after the initial read. A future API should return a conflict and offer to reload the latest state.

PostgreSQL defaults populate timestamps on insert. A trigger preserves creation time, records update time and sets the version to the previous value plus one. That matches Hibernate's increment while also invalidating stale entities after direct SQL updates. Native writers still need a version predicate to protect their own read-modify-write cycles.

Read-only shelf queries filter by user and status and map results to DTOs inside the transaction. Private endpoints obtain the owner from the authenticated principal. Repository predicates and foreign keys alone cannot authenticate a caller. Database row-level security is not configured.

## Embeddings

Leave `EMBEDDING_MODEL` empty and `EMBEDDING_DIMENSIONS=0` to disable writes. To enable storage, specify a unique provider, model and revision in the model key and set the provider's output size from 1 to 16,000. Pick a new key when changing the embedding space, even if the size stays the same.

[EmbeddingService](backend/src/main/java/com/luma/documents/EmbeddingService.java) accepts an already computed vector. It verifies the length and chunk owner, registers a model on first use and rejects a different size for an existing key. Keep slow provider calls outside this transaction. Each chunk can have one vector per model.

PostgreSQL computes `dimensions` using `vector_dims(embedding)`. The foreign key from `(model_id, dimensions)` to `embedding_models` rejects mismatches independently of Java. This allows a new model to be backfilled alongside an old one. The [research service](docs/research.md) isolates the owner, selected documents and exact model before ranking. Benchmark relevance before switching over and retain the previous vectors for rollback. Exact cosine retrieval runs when AI is enabled. No approximate similarity index is required for the scoped queries.

## Indexing and performance

- PostgreSQL supplies indexes for primary and unique keys. Separate indexes support reverse lookups such as finding books by author. Each additional index costs space and write time.
- The progress index `(user_id, status, updated_at DESC, id)` matches the shelf filter and sort. The UUID breaks timestamp ties. `Slice` reports whether another page exists without a full count. Shelf pages are zero-based and limited to 1–100 rows. Deep offsets scan discarded rows and concurrent edits can shift pages. Use a cursor on the ordered pair for large feeds.
- Lazy relationships limit unnecessary reads. Fetch the book with a shelf entry and bulk-load author and category links for a page of book IDs. This avoids one query per book and keeps collection joins from duplicating results during pagination.
- Use `EXPLAIN (ANALYZE, BUFFERS)` on representative read queries before adding indexes. Alphabetical ordering indexes do not optimize arbitrary substring searches. Vector scans grow with passage count and dimensionality. Benchmark exact search first, then consider a partial index for one model with a fixed-dimension cast if the chosen index supports that size. Measure recall after ownership filtering.
