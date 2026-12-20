# Private document ingestion

Sign in and open [Documents](http://localhost:5173/documents). Drop one file or choose it with the keyboard. Confirm your permission to use the material, optionally name a folder, and upload. The progress bar measures bytes sent by the browser. The server returns 202 after storage. The list refreshes while work is queued. Preview shows one extracted passage at a time with the original page number. Adjacent passages can repeat text because of overlap.

Only upload material you own, are licensed to use, or know to be in the public domain. Rights are declared by the uploader. Luma does not verify copyright or bypass encryption.

## Flow

```mermaid
flowchart TD
    A[Authenticated multipart request] --> B[Check size, filename, media type and bytes]
    B --> C[Reserve owner and checksum in PostgreSQL]
    C --> D[Write object under a random UUID]
    D --> E[Pending document]
    E --> F[Worker obtains a time-limited lease]
    F --> G[Verify stored bytes]
    G --> H[Read UTF-8 or run PDFBox child JVM]
    H --> I[Clean text and split by page]
    I --> J[Publish all chunks and READY atomically]
    H --> K[OCR required or permanent failure]
    G --> L[Retry transient failure]
    L --> E
    M[Document or account deletion] --> N[Remove rows and queue storage key atomically]
    N --> O[Retry object deletion until acknowledged]
```

The [controller](../backend/src/main/java/com/luma/documents/DocumentController.java) accepts only authenticated readers. The [service](../backend/src/main/java/com/luma/documents/DocumentService.java) takes identity from the session. It scopes metadata, preview, rename, folder changes, retries and deletion to that owner. Neither an administrator nor a client-provided ID can override the owner. Responses omit object paths and checksums. An exact duplicate returns 409 within one account. Different users get independent keys and independent deletion.

[Flyway V9](../backend/src/main/resources/db/migration/V9__document_ingestion.sql) adds fields to existing document rows. Older metadata without a format and checksum stays outside the worker queue. A managed upload reserves an UPLOADING row before external storage. A bounded storage write holds the reservation row lock to serialize against account deletion. A failed write removes the reservation and queues cleanup. After five minutes a worker reaps abandoned, unlocked reservations.

The [worker](../backend/src/main/java/com/luma/documents/DocumentPipeline.java) polls PostgreSQL every 1.5 seconds after the previous iteration finishes. Each instance processes one file at a time. An atomic update with `FOR UPDATE SKIP LOCKED` lets other instances choose different jobs. A four-minute lease permits crash recovery. The final transaction checks the lease token before replacing chunks. Deletion or a newer claim invalidates an old worker. There is no database transaction open during PDF parsing.

| State | Meaning and recovery |
| --- | --- |
| UPLOADING | A reservation exists. Storage has not yet been confirmed. |
| PENDING | Waiting for processing or an automatic retry. |
| PROCESSING | Worker checks the stored length and SHA-256 digest, then extracts and chunks text. |
| READY | Text preview and chunks are available. [Research indexing](research.md) has its own state when enabled. |
| OCR_REQUIRED | PDF has no usable extracted text. Blank pages can also cause this. Run OCR externally and upload the searchable version. |
| FAILED | Encrypted, corrupt, oversized, timed-out or mismatched input needs a corrected file. A transient processing failure gets up to three attempts, with ten and twenty seconds between attempts, then offers manual retry. |

## Parsing and limits

The browser checks the name and size. Spring limits the multipart request to 11 MiB and the file to 10 MiB. The service enforces a configurable lower limit, checks the extension, declared media type and PDF signature, rejects path separators, and validates nonempty UTF-8 text without binary controls. A PDF header is preliminary validation. [Apache PDFBox](https://pdfbox.apache.org/download.html) performs structural parsing asynchronously. A signature-only damaged file can be accepted for processing and then fail. The UI renders text through React, never raw HTML or an embedded PDF viewer. Originals have no public serving route.

The PDF reader uses a separate Java process with a 160 MiB heap, a 90-second timeout and a limited environment. The child communicates via pipes. Keep the Java executable available in the runtime. Resource limits reduce the effect of malformed inputs. They do not provide OS-level sandboxing or malware detection. See the [OWASP upload guidance](https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html). Before public exposure, enforce request and storage quotas, isolate the parser at OS level, restrict its network access, and evaluate malware screening and reverse-proxy limits.

- A PDF may contain up to 500 pages. Each TXT is one logical page. Extraction accepts up to 2,000,000 UTF-16 units and 10,000 chunks per file. Very long TXT files can fit the upload limit and exceed the extraction limit.
- Normalize line endings, remove unsafe controls, collapse horizontal whitespace and preserve paragraph breaks. Blank pages produce no passages. For mixed PDFs only selectable text is extracted. OCR is not performed.
- Split by Unicode code point within each page. Defaults are 1,200 characters and 150 characters of overlap. Each chunk records a zero-based global ordinal, a one-based page in both page fields and cleaned content. The document foreign key determines the owner. New chunks prefer sentence and word boundaries. When enabled, a separate indexer embeds the published chunks.
- A folder is a flat label. Renaming a file or moving it changes only metadata. Preview reads persisted chunks. Search filters document names, not passage contents.

## Storage and deletion

Use the [setup guide](setup.md) and [.env.example](../.env.example). No additional local services are needed. Restart Spring after configuration changes.

| Setting | Meaning |
| --- | --- |
| `DOCUMENT_DIRECTORY` | Development only. Absolute, private directory outside the web root. Defaults to `.luma/documents` under the Java user's home. Restrict OS permissions to the API account. |
| `DOCUMENT_MAX_BYTES` | 1–10485760, default 10485760 |
| `DOCUMENT_CHUNK_SIZE` | 64–16000 |
| `DOCUMENT_CHUNK_OVERLAP` | From zero to strictly less than the chunk size. Changes apply to subsequent jobs. |
| `DOCUMENT_BUCKET` and `DOCUMENT_REGION` | Required with profile `prod`. Use a dedicated private bucket. |
| `DOCUMENT_ENDPOINT` | Optional HTTPS endpoint for an S3-compatible provider. |
| `DOCUMENT_PATH_STYLE` | Set true for providers that require path-style access. |

Production uses the [AWS SDK default credentials chain](https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/credentials-chain.html). Prefer a workload role. Keep credentials in runtime secret management. Grant read, write and delete only under `documents/`. Block public access and enable encryption at rest. Keep one storage location per database. Migrate objects and drain cleanup work before changing the bucket or directory. Use an unversioned bucket for physical removal on delete, or explicitly manage prior versions, retention and backups. Provider retention rules can delay permanent erasure.

Document deletion removes access immediately at commit. Database cascades remove passages, vectors and conversation links. A trigger records the generated key in `document_file_deletions` in the same transaction, including account deletion. The worker deletes the object idempotently and acknowledges the queue item only after success. Database rollback leaves the file intact. This avoids relying on a single request to commit two independent storage systems. Monitor delayed deletions and failed jobs without logging content or storage keys.

```sql
SELECT count(*) AS pending, max(attempts) AS most_attempts,
       min(created_at) AS oldest FROM document_file_deletions;
SELECT status, failure_code, count(*) FROM documents GROUP BY status, failure_code;
```

## REST contract

Paths below use `/api/v1/me/documents`. Follow [session and CSRF setup](authentication.md). Invalid fields return 400, unknown or foreign IDs 404, duplicates and stale versions 409, size limits 413 and storage outages 503.

| Request | Result |
| --- | --- |
| GET base | `q`, `folder`, zero-based `page`, `size` up to 100. Returns items, folder choices, upload limit and a next-page flag. |
| POST base | Multipart `file`, `rights` (OWNED, LICENSED or PUBLIC_DOMAIN), optional `folder`. Returns 202 with metadata. |
| GET `/{id}` | Owner-visible status, progress metadata, version and any failure code. |
| GET `/{id}/chunks` | READY passages, `page` and `size` up to 50. |
| PUT `/{id}` | JSON `label`, `folder` and `version`. An empty folder unfiles a document. |
| POST `/{id}/retry?version=N` | Requeue an eligible transient failure. |
| DELETE `/{id}?version=N` | Returns 202. Private rows are removed, storage cleanup is asynchronous. |

Run `.\mvnw.cmd verify` from `backend` with Docker available. The ingestion tests generate their own tiny PDFs and exercise PostgreSQL and local storage. The S3 test uses a loopback HTTP fixture. Verify credentials, permissions and retention against a disposable private bucket before deploying.
