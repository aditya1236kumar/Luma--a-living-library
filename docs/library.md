# Personal library

Sign in, open a book in Explore or Collection and select the bookmark. Choose a status, optionally check Favorites, then save. In **My library**, use **Manage shelves** to create or rename a collection. Reopen the bookmark to assign any combination of shelves and tags or update progress. Open **Notes, bookmarks & sessions** on a saved book to write a note, mark a page or log a completed time interval. Journal changes save independently of the reading form.

## What a save means

- A reader has one progress record per work, even if two ISBNs refer to that work. A work can belong to several custom shelves. Deleting a custom shelf removes only its memberships. Removing a book explicitly deletes the reader’s progress, memberships, journal, tags, rating and review in one transaction. Other readers and shared catalog metadata remain intact.
- Want to Read requires 0%, Currently Reading, On Hold and Dropped allow 0–99%, and Completed requires 100%. Favorites is an independent filter. The default shelves are computed from these fields, so new users need no seed rows.
- Enter a percentage or a page pair. The reader supplies the length of their copy. With pages, use `floor(100 × currentPage / totalPages)`. A partial last page never rounds to 100%. Enter the last page by selecting Completed. Unknown dates stay empty. Start and completion must be in order and in the past or today. Only completed books accept a completion date.
- A session records its actual start and end, with an optional positive page count. The browser converts local times to instants. There is no running timer or inferred reading time. The [dashboard](analytics.md) uses these intervals and explicit page counts. A rating is 1–5 stars. Reviews and notes are private.
- Library saves accept the browser’s IANA region in the `zone` query parameter for local date validation. It defaults to UTC.
- Guests keep basic shelves and percentage in this browser. Sign in to use the full library. Guest records stay separate. Account data lives in PostgreSQL. TanStack Query stores signed-in results in memory under the reader’s ID. An optimistic edit temporarily updates that cache. Failed edits restore the snapshot unless a newer value replaced it or logout cleared the cache. The client then refreshes the query.

## HTTP contract

All paths below are relative to `/api/v1/me/library` and require an [authenticated session](authentication.md). Send a valid `X-CSRF-TOKEN` on writes. The server derives the owner from the principal, including for administrators. A key is a curated ISBN-13 or Open Library work ID.

| Method and path | Behavior |
| --- | --- |
| `GET /` (base path without trailing slash) | Array ordered by progress ID. Optional `q` searches title, author or ISBN. Combine `status`, `shelf` (UUID), `tag` and `favorites=true`. Pages are zero-based. Default size 100, maximum 100. For cursor paging use the last row’s `cursor` as `after` with page zero. Use `editionsOnly=true` to select works with local editions. The curated routes use this smaller scope. |
| `PUT /{key}` | Create without `version`. Replace reading details using the returned version for edits. Success returns 204. |
| `DELETE /{key}?version=N` | Remove the book and its private data. |
| `GET /organization` | Custom shelves with IDs and versions plus the reader’s layout. |
| `PUT /organization/view?view=LIST` | Persist `LIST` or `GRID`. |
| `POST /shelves` | Create with `{"name":"Weekend"}`. Names are unique per reader ignoring case and surrounding spaces. Default names are reserved. |
| `PUT /shelves/{id}?version=N`, `DELETE /shelves/{id}?version=N` | Rename using the same name payload, or delete. |
| `GET /{key}/journal/{kind}` | Array with `page` and `size`, default 20 and maximum 100. |
| `POST /{key}/journal/{kind}` | Create one entry. For `notes` send `body`, for `bookmarks` send `pageNumber` and for `sessions` send ISO instants `startedAt` and `endedAt` with optional `pagesRead`. |
| `PUT /{key}/journal/{kind}/{id}?version=N`, `DELETE /{key}/journal/{kind}/{id}?version=N` | Edit or delete an owned entry. |

Example initial save for `PUT /api/v1/me/library/9780441172719` with an illustrative reader-supplied page count

```json
{
  "status": "READING",
  "percent": 25,
  "currentPage": 100,
  "totalPages": 400,
  "startedOn": "2026-01-02",
  "completedOn": null,
  "favorite": true,
  "tags": ["fiction"],
  "shelfIds": [],
  "rating": null,
  "review": null
}
```

Status values are `TO_READ`, `READING`, `ON_HOLD`, `DROPPED` and `FINISHED`. Send the complete form on edits. Omitted pages, dates, rating and review clear those values. Omitted tags, shelf IDs and favorite preserve the existing selections. The API accepts up to 30 distinct tags of 40 characters each, 100 shelf assignments per save, and 10,000 characters per note or review. A version conflict or duplicate insert returns 409, invalid progress returns 400, and missing or foreign private resources return 404.

## Tradeoffs

Spring transactions serialize edits to the same progress record using a row lock. Version comparison after acquiring the lock guards against stale form submissions. Unique indexes handle concurrent inserts. Journal entries and custom shelves have their own versions. Raw SQL projection queries keep dynamic filters and arrays in a single round trip. The Open Library fetch runs before the library write transaction to avoid holding a database connection during external I/O.

The current reader provider loads the paginated collection into memory so catalog cards can show saved state and counts across views. The dashboard renders 24 results at a time. For large collections, measure response sizes and move counts, filtering and saved-state lookup to dedicated server queries. Offset pages can shift during concurrent writes. Historical reread cycles and automatic timers are outside this phase.

See [setup](setup.md) for database and mail services and [the schema](../DATABASE.md) for migration details.
