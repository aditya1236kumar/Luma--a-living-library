# Book discovery

## Run locally

Follow the [quick start](../README.md#start-luma-20-locally). The API needs PostgreSQL with pgvector and outbound HTTPS to Open Library. Public discovery works without a login or API key. Run `docker compose up -d --wait db`, then `.\mvnw.cmd spring-boot:run` from `backend`. In a second terminal at the root run `npm --prefix frontend ci` and `npm --prefix frontend run dev`.

- [Explore](http://localhost:5173/explore) starts with two labeled editorial shelves. Search a title or choose Author, Subject or ISBN. Select a genre or language independently, or type a first publication year and press Enter. Choose newest, oldest or relevance. Filters reset paging.
- [A live work](http://localhost:5173/books/openlibrary/OL45804W) shows available metadata. Edition details refer to one selected publication. The work can have many other editions. Open Library and Internet Archive links let readers check availability. Luma does not promise full-text access.
- [Luma’s collection](http://localhost:5173/collection) searches only the 20 bundled books, even if the provider is unavailable. Every live failure has a separate retry state. No failed or empty query switches to curated results.

## How requests flow

React sends public queries to Spring without credentials. The browser keeps the active search in its URL. TanStack Query keys include all filters and the page. Fetch receives its abort signal, so replacing a search cancels the previous browser request. Suggestions wait 400 ms and require at least three characters. The UI suppresses suggestions while entering an ISBN. Tab moves into suggestion links and Escape dismisses them. Related titles are a separate subject query, or an author query when subjects are missing. The current work is excluded.

[BookProvider](../backend/src/main/java/com/luma/books/discovery/BookProvider.java) defines normalized works, editions, queries, pages and details. [CatalogService](../backend/src/main/java/com/luma/books/discovery/CatalogService.java) validates input and caches successful responses. [OpenLibraryProvider](../backend/src/main/java/com/luma/books/discovery/OpenLibraryProvider.java) handles the search syntax, identifiers and JSON format. [OpenLibraryClient](../backend/src/main/java/com/luma/books/discovery/OpenLibraryClient.java) handles HTTP and throttling. A second provider can implement the same contract. Simultaneous providers would require an explicit routing policy, provider-specific cover and reading links, and namespaced client identifiers.

### Public endpoints

| GET route under `/api/v1` | Parameters |
| --- | --- |
| `/books` | `q` up to 120 characters, `field` of `all`, `title`, `author`, `subject` or `isbn`, optional `genre`, `year` and `language`. Require a term or filter. `sort` accepts `relevance`, `oldest` or `newest`. `page` is 1–100 and `limit` is 1–24, default 12. |
| `/suggestions` | Same term, field and filters. Returns up to five matching works. |
| `/books/{id}` | Open Library work ID such as `OL45804W`. Optional `isbn` selects a matching edition. |

`language` is a three-letter Open Library language code such as `eng`. It restricts matching works to those with a corresponding edition. A genre is an additional subject constraint. A first publication year applies to the work. ISBN search removes spaces and hyphens, uppercases X and verifies the ISBN-10 or ISBN-13 checksum. Open Library chooses the representative edition for a work search. Details start with a work-key search and then request the work and selected edition records. Optional enrichment failures yield `partial: true` and a retry action. Absent metadata stays absent.

`provider` and `cached` identify the origin of each response. For searches `data.returned` is the number of usable works on this page. `data.total` is the reported count or null. `totalRelation` is exact only when confirmed by the provider. Other reported counts are estimated. Missing counts are unknown. For non-exact counts a full page allows trying the next page. No more than 100 pages are exposed per query. An empty page beyond the results links back to page one. A malformed payload or a nonempty page with no usable works is an error.

| HTTP status | Meaning |
| --- | --- |
| 200 | Results, a valid empty page, or work details |
| 400 | Bad search, filter, ISBN, page, limit or identifier |
| 404 | No matching work |
| 502 | Connection failure, malformed response or unexpected provider status |
| 503 | Upstream unavailable, busy, throttled or in cooldown |
| 504 | Provider timeout |

### Configuration and operational limits

| Environment setting | Default | Purpose |
| --- | --- | --- |
| `OPEN_LIBRARY_CONTACT` | Empty | Operator email in the User-Agent for identified traffic |
| `CATALOG_CONNECT_TIMEOUT` | 3s | TCP connection limit |
| `CATALOG_REQUEST_TIMEOUT` | 8s | Deadline per HTTP attempt, including response body |
| `CATALOG_RETRIES` | 1 | Additional attempts, bounded from 0 to 2 |
| `CATALOG_CACHE_TTL` | 20m | Expiry after write for local Caffeine caches |
| `OPEN_LIBRARY_URL` | https://openlibrary.org | Backend-only override for a trusted provider or loopback fixture |

Comply with [Open Library’s API policy](https://openlibrary.org/developers/api). Identify regular traffic using a real operator contact. The process spaces requests at least one second apart anonymously and 334 ms apart with a contact. The shared gate also covers retries and detail lookups. A 429 or 503 with Retry-After starts a cooldown. The client retries transport failures and selected transient statuses. Caffeine limits the instance to 256 search pages, 512 detail responses and 1,500 recently seen works. Negative searches can be cached. Errors and partial details are not retained as complete results.

This setup targets low-volume, human-initiated discovery. Each JVM has its own quotas and cache. Coordinate throttling across instances before scaling. Open Library discourages use as a high-volume data backend. Plan a local catalog built from permitted data dumps or a licensed provider before higher traffic. Cover images load directly from the [Covers API](https://openlibrary.org/dev/docs/api/covers) by ID. See the [Search API](https://openlibrary.org/dev/docs/api/search) and [Works and Editions API](https://openlibrary.org/dev/docs/api/books).

## Saved works

As of Phase 9, searches request subject metadata. Newly inserted Open Library works retain up to 20 usable subjects as category links. Existing imports and matched local editions keep their original metadata. [Recommendations](recommendations.md) also match authors when subjects are absent.

Guests store a small work snapshot with progress. For signed-in readers, `/api/v1/me/library/{key}` accepts an existing local ISBN or provider work ID. On first save the backend resolves trusted metadata before opening its import transaction. It reuses an existing bundled work when the selected ISBN matches, otherwise imports the provider work, cover ID and ordered author credits. No description or copyrighted book text is saved. A different ISBN for the same title may need reconciliation with the local catalog. Titles alone never identify a work. Saved records stay available in My Library if Open Library is down. Live descriptions and related queries still require the provider.

## Verification

From `backend` run `.\mvnw.cmd "-Dtest=OpenLibraryTest" test` for deterministic HTTP tests with a local mock provider. Use `.\mvnw.cmd clean verify` for the full database-backed suite. See [database testing](../DATABASE.md#integration-tests) for the native alternative. At the root run `npm --prefix frontend test`, `npm --prefix frontend run lint`, `npm --prefix frontend run format:check` and `npm --prefix frontend run build`.

For a separate live check with the web app running, repeat the first request to inspect the cache indicator. Provider totals and metadata can change.

```powershell
Invoke-RestMethod 'http://localhost:5173/api/v1/books?field=title&q=Fantastic+Mr+Fox'
Invoke-RestMethod 'http://localhost:5173/api/v1/books?field=isbn&q=9780141327761'
Invoke-RestMethod 'http://localhost:5173/api/v1/books/OL45804W'
```

The original Java and Netlify prototypes remain independent. Their search adapters no longer substitute fixed titles or inflate totals. The new provider abstraction, caches and full discovery interface are in Spring and React. No deployment or domain cutover is part of this phase.
