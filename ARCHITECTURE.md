# Luma 2.0 architecture

Luma has one React application, one Spring Boot deployment and one PostgreSQL database. Business features share the JVM and transaction manager. This keeps a shelf change, a progress change and related constraints within a single database transaction. The cost is shared CPU, memory and failure modes across web requests and workers.

[System diagram](README.md#technology-and-architecture) · [Schema](DATABASE.md#entity-relationships) · [Research pipeline](docs/research.md#architecture) · [Deployment](DEPLOYMENT.md)

## Boundaries

```mermaid
flowchart TB
    UI["React routes and query cache"] -->|same origin| Proxy["Vite or Caddy"]
    UI -->|guest library| Browser[("Browser storage")]
    Proxy -->|"/api/v1"| Web
    subgraph Spring["Java 25 modular monolith"]
      Web["Spring Security and MVC"] --> Catalog["Catalog service and local cache"]
      Web --> Private["Account, library, preferences and analytics"]
      Web --> Docs["Document service"]
      Web --> Ask["Research service"]
      Worker["Document and indexing workers"]
    end
    Catalog --> OL["Open Library"]
    Private --> PG[("PostgreSQL + pgvector")]
    Docs --> PG
    Docs --> Objects["Local directory or private bucket"]
    Worker --> PG
    Worker --> Objects
    Worker --> Embeddings["Embedding provider"]
    Ask --> PG
    Ask --> Embeddings
    Ask --> Chat["Chat provider"]
```

The [frontend](frontend/src) groups UI by feature. The [backend](backend/src/main/java/com/luma) groups controllers, services, persistence and supporting types by domain. JPA maps entities. JDBC handles operations such as aggregate queries, atomic reservations and vector ranking. Flyway owns schema changes. Hibernate validates the mapping at startup.

## Follow a request

| Path | Implementation | Evidence to inspect |
| --- | --- | --- |
| Search for a book | [CatalogService](backend/src/main/java/com/luma/books/discovery/CatalogService.java) normalizes provider results through the discovery package. The [client](frontend/src/features/catalog/discovery.ts) keeps live search separate from bundled selections. | [Provider cases](backend/src/test/java/com/luma/books/discovery/OpenLibraryTest.java) and [search UI](frontend/src/features/catalog/SearchBox.test.tsx) |
| Sign in and access private records | [SecurityConfig](backend/src/main/java/com/luma/auth/SecurityConfig.java) protects requests. The session identifies the reader. Resource queries also check ownership. | [Account tests](backend/src/test/java/com/luma/AccountTest.java) |
| Save a book | [ReaderProvider](frontend/src/features/reader/ReaderProvider.tsx) manages guest state and optimistic changes. [LibraryService](backend/src/main/java/com/luma/library/LibraryService.java) handles account operations. | [Library updates](backend/src/test/java/com/luma/library/LibraryUpdateTest.java) |
| Suggest a book | [PreferenceService](backend/src/main/java/com/luma/recommendations/PreferenceService.java) stores choices. The [browser ranker](frontend/src/features/recommendations/rank.ts) reranks editorial candidates with explicit signals and optional history. | [Ranking evaluation](frontend/src/features/recommendations/evaluation.test.ts) |
| Calculate reading activity | [AnalyticsService](backend/src/main/java/com/luma/analytics/AnalyticsService.java) uses recorded events and calendar boundaries. | [Analytics tests](backend/src/test/java/com/luma/analytics/AnalyticsTest.java) |
| Upload a private file | [DocumentService](backend/src/main/java/com/luma/documents/DocumentService.java) accepts an authorized file. [DocumentPipeline](backend/src/main/java/com/luma/documents/DocumentPipeline.java) claims work and persists page-aware chunks. | [Ingestion tests](backend/src/test/java/com/luma/documents/DocumentIngestionTest.java) |
| Ask about a passage | [ResearchService](backend/src/main/java/com/luma/ai/ResearchService.java) coordinates retrieval and generation. [Evidence](backend/src/main/java/com/luma/ai/Evidence.java) checks attribution before release. | [Research tests](backend/src/test/java/com/luma/ai/ResearchTest.java) and [local model results](AI-EVALUATION.md) |

## Consistency across systems

A SQL transaction cannot atomically commit a change to an independent object store. For deletion, a trigger records the generated storage key in `document_file_deletions` inside the transaction that removes access. A worker retries physical deletion and acknowledges it after success. An operator must monitor the queue because inaccessible bytes may still exist. [Storage lifecycle](docs/ingestion.md#storage-and-deletion)

```mermaid
sequenceDiagram
    participant Reader
    participant API
    participant DB as PostgreSQL
    participant Worker
    participant Store as File storage
    Reader->>API: Delete document with version
    API->>DB: Check owner and version, delete in transaction
    DB->>DB: Cascade dependent data and queue object key
    DB-->>API: Commit
    API-->>Reader: Document removed
    Worker->>DB: Read pending cleanup
    Worker->>Store: Delete generated key
    alt Success
        Worker->>DB: Acknowledge cleanup
    else Storage unavailable
        Worker->>Worker: Retry later
    end
```

Extraction uses a time-limited job claim. PostgreSQL locks the selected work briefly. PDF parsing runs outside that transaction. Checking the claim again before writing chunks prevents an expired worker from overwriting a more recent result. The [indexer](backend/src/main/java/com/luma/ai/ResearchIndex.java) tracks work for a particular embedding space.

## Retrieval and privacy

An authenticated question selects one to five indexed documents. Ranking considers eligible passages for the owner and configured model. The default search takes up to six passages with a 0.35 score cutoff. The context budget is 6,000 characters, distinct from the model’s token window. An embedding model change can invalidate distances even when dimensions match. Use a new model identity and reindex.

The prompt separates untrusted excerpts from instructions. Citation checks constrain the identifiers and text the reader sees. They cannot guarantee entailment or prevent every prompt injection. Inspect source pages, especially for summaries of long documents. [UsageLedger](backend/src/main/java/com/luma/ai/UsageLedger.java) reserves per-reader and global capacity. Operation counts alone cannot predict a provider invoice.

## Operating decisions

- **Failure isolation.** Readiness includes the database. Liveness is separate. A catalog outage should surface in discovery without replacing results with unrelated books. A model failure leaves the ordinary library usable.
- **Performance.** Public metadata uses a bounded in-process cache. Private answers are scoped to conversations. The [benchmark](PERFORMANCE.md) gives evidence for reducing deep-page database work. It provides no basis for adding Redis today.
- **Scale.** The production design exposes only the Caddy edge. Sessions, local request counters and cache entries belong to an individual API process. Before adding replicas, address session routing, shared throttling and the combined connection budget. Test queue recovery and competing workers.
- **Legacy boundary.** [Main.java](src/Main.java), [the static site](public), [Netlify function](netlify/functions/api.mts) and [Netlify configuration](netlify.toml) remain independent. The prototype audit in [AUDIT.md](AUDIT.md) describes the earlier revision. A public cutover still requires staging evidence and separate approval.
