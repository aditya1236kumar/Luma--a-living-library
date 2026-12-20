# Ask Luma and document-grounded research

The [production budget](../DEPLOYMENT.md#ai-spend-controls) caps UTC-day reservations across all readers. AI_GLOBAL_DAILY_QUESTIONS covers questions including query embeddings. AI_GLOBAL_DAILY_CHUNKS covers indexing. Exhausting the deployment quota can block a request even if the reader still has personal quota.

[Ask Luma](http://localhost:5173/ask) is a signed-in workspace. Upload material you have permission to process in [Documents](ingestion.md). Wait for extraction and then indexing. Select one to five indexed documents. Questions can use the last turn of the same conversation. Choose a new conversation to change sources. Summaries, concepts, comparisons and study questions use the same evidence controls. A comparison requires at least two documents. Opening a numbered reference shows the precise passage and page sent to the model.

The workspace is document-only. There is no general-knowledge fallback. A summary covers the selected passages and can omit material from a long text. Review the primary sources, especially when decisions depend on a precise fact. Removing any selected document also removes conversations that used it.

## Architecture

```mermaid
flowchart TD
    D[Private PDF or TXT] --> P[PDFBox or UTF-8 extraction]
    P --> C[Page-aware chunks in PostgreSQL]
    C --> J[Leased indexing job for one embedding space]
    J --> E[Spring AI embedding model]
    E --> V[pgvector plus model key and chunk ID]
    Q[Question and document IDs] --> A[Session, ownership, index and daily limit checks]
    A --> H[Bounded previous turn]
    H --> X[Query embedding]
    X --> R[Authorized cosine ranking and cutoff]
    V --> R
    R -->|No usable passages| N[Insufficient evidence]
    R -->|Selected excerpts| B[Bounded context and untrusted-data rules]
    B --> L[Spring AI streaming chat model]
    L --> F[Validate references and evidence]
    F -->|Unsupported| U[Withhold unverified claims]
    F --> S[Stream checked claims as NDJSON]
    S --> T[Versioned transcript with chunk links and usage]
    T --> H
```

**Chunking.** Luma preserves page boundaries, prefers sentence or word breaks near the configured end and carries an overlap forward. Short passages improve targeting. Very short passages can separate a conclusion from its qualifications. Overlap repeats some text but retains nearby context. Existing chunks remain stable until re-ingestion.

**Embeddings.** A model maps text to a vector of numbers. The query and passage must use the same embedding space. The configured key identifies a provider, model and revision. Changing the space requires a fresh key even if the new vectors have the same length. Spring AI calls a real embedding endpoint. Java checks length, finiteness and magnitude. PostgreSQL enforces registered dimensions. Previously indexed vectors can coexist while a new key is populated.

**Retrieval.** The database first materializes chunks from the authenticated owner, selected IDs, active model and READY documents. Exact cosine similarity is `1 - (embedding <=> query)` using [pgvector](https://github.com/pgvector/pgvector). Close directions indicate related language. The score is not a probability of correctness. For broad study tools ranking uses 30% query similarity and 70% similarity to the document centroid, the mean vector for that document. The cutoff applies before ranking. The first qualified passage of each source has priority, then score breaks ties. Exact search avoids cross-model approximate indexes but costs more for larger selections.

**Context windows.** A model can only process a bounded amount of text per request. A character budget limits retrieved text independently of the previous turn and question. The question is limited to 800 characters and the previous question and answer to 300 and 450 characters. A conversation accepts 40 turns. Tokens are model-specific units. A character limit cannot guarantee a particular input token count. Lower the limits or chunk size for a smaller model. The SDK requests an output token cap and Luma also caps streamed output at 24,000 characters.

**Attribution.** Factual questions request short, extractive language-model responses. For unnumbered answers the server attaches a reference only when exactly one supplied excerpt contains all substantive words and the response adds a term beyond the question. For numbered claims the server resolves each supplied reference against the current context. It rejects unknown numbers, unverifiable figures, links and malformed reference syntax. It never accepts provider-selected page numbers or file paths. This is a provenance and lexical check. Negation, misleading paraphrases and other semantic errors can still pass. The evaluation checks actual answers separately.

**Streaming.** The server consumes the provider stream, buffers a line while checking its evidence, then flushes an accepted claim to the browser. The first visible update may be the entire response for a single sentence. Comparisons wait for references from every chosen document. A final event identifies the persisted conversation. The browser reloads authoritative history. Interrupted streams report an error. A missing model, invalid reference or absent evidence does not trigger an invented answer.

## Setup

Use [the normal application setup](setup.md) and Java 25. AI is disabled by default. Enabling indexing makes **all READY documents in the configured database** eligible for the configured embedding provider, including previously uploaded files. The chat endpoint receives selected passages, the question and limited history. Confirm permission and provider retention rules before enabling either endpoint. For a shared deployment, review consent, storage retention, data residency and provider logging first.

### Local CPU option

The measured run used [llama.cpp](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md) build b13526 and two GGUF files from the [all-minilm](https://ollama.com/library/all-minilm) and [Qwen 2.5 0.5B](https://ollama.com/library/qwen2.5:0.5b) registries. With Windows x64, run [the optional download script](../infrastructure/local-research.mjs) once from the root. It checks SHA-256 digests before extraction. The files live in the ignored `.local/ai8` folder. Review the models' terms before use.

```powershell
node infrastructure/local-research.mjs
```

Start these processes in separate terminals at the repository root and leave them running.

```powershell
.\.local\ai8\runner\llama-server.exe --model .local/ai8/all-minilm.gguf --alias all-minilm --host 127.0.0.1 --port 18182 --embedding --pooling mean --threads 2 --ctx-size 512 --batch-size 512 --ubatch-size 512 --parallel 1 --no-webui --log-disable

.\.local\ai8\runner\llama-server.exe --model .local/ai8/qwen2.5.gguf --alias qwen2.5 --host 127.0.0.1 --port 18181 --threads 2 --ctx-size 4096 --batch-size 256 --ubatch-size 128 --parallel 1 --no-webui --log-disable
```

Set the following values in the existing ignored `.env` and restart Spring. The small model is suitable for exercising the pipeline. It can omit references, produce weak comparisons or abstain on longer passages.

```dotenv
AI_ENABLED=true
EMBEDDING_MODEL=all-minilm:797b70c4
EMBEDDING_DIMENSIONS=384
AI_EMBEDDING_MODEL=all-minilm
AI_EMBEDDING_URL=http://127.0.0.1:18182/v1
AI_CHAT_MODEL=qwen2.5
AI_CHAT_URL=http://127.0.0.1:18181/v1
AI_MAX_TOKENS=256
```

### Hosted endpoints

[Spring AI](https://docs.spring.io/spring-ai/reference/integrations/models/openai/chat.html) uses OpenAI-compatible chat completions and embedding APIs. Configure the two model names and base URLs independently, including the provider's version path. For non-loopback hosts use HTTPS and inject `AI_CHAT_KEY` and `AI_EMBEDDING_KEY` using runtime secrets. Keep these values out of Vite and version control. Loopback servers may use blank keys. The SDK then gets a disposable random value. Ensure the provider supports streamed chat, float embeddings and the requested token cap. No hosted credentials are required for the local run.

| Setting | Default | Meaning |
| --- | --- | --- |
| AI_TOP_K | 6 | At most 12 candidates |
| AI_MIN_SCORE | 0.35 | Relevance cutoff from 0 to 1 |
| AI_CONTEXT_CHARS | 6000 | Text budget of 500 to 32000 |
| AI_MAX_TOKENS | 512 | Output cap of 16 to 4096 |
| AI_TIMEOUT_SECONDS | 120 | SDK request deadline of 5 to 300 seconds |
| AI_DAILY_QUESTIONS | 30 | Per-user requests per UTC day |
| AI_DAILY_CHUNKS | 500 | Per-user indexing attempts per UTC day |

## Operations and privacy

The indexing worker claims one chunk at a time and tracks progress per document and registered model. It resumes after a lease expires and retries ordinary failures three times before offering manual retry. A quota pause lasts until midnight UTC. A changed model key backfills existing chunks. One document being indexed does not disable its text preview. Exact search and synchronous streaming hold resources per query. Benchmark concurrency and add deployment-level request limits before a public launch.

The server derives identity from the session. It checks scope before embedding, again before generation, and when storing history. Chat writes lock source rows, check the observed conversation version and save messages and citation links atomically. Foreign IDs return 404. The database trigger removes a related conversation before its source is deleted. Existing catalog and upload functions work when AI is disabled.

Uploaded passages and prior answers are untrusted. The application filters common instruction-like content, separates system policy from evidence, neutralizes bracketed reference text in uploaded passages and exposes no model tools or external actions. The UI renders plain text and opens references from database records. These measures reduce prompt injection risk. They cannot guarantee semantic accuracy or detect all adversarial instructions.

A request reservation counts even when generation fails or evidence is insufficient. The ledger records outcome, elapsed time and provider-reported usage when available. Indexing and questions use separate counters. Input tokens on the answer include query embedding and generation when both are reported. Unknown counts remain unset. Raw prompts are not stored in the ledger. Conversations and uploaded data remain private user data in PostgreSQL.

## HTTP interface

All routes are under `/api/v1/me/research`. Follow [authentication and CSRF setup](authentication.md). See [evaluation](../AI-EVALUATION.md) for the measured results.

| Request | Result |
| --- | --- |
| GET base | Model availability, owner-scoped sources, index counts and quota |
| POST `/sources/{id}/retry` | Requeue an owned failed index |
| POST `/ask` | Stream newline-delimited JSON with `claim`, `done` or `error` events |
| GET `/conversations?page=0` | Newest 30 threads per page |
| GET or DELETE `/conversations/{id}` | Read private turns and citations or delete the transcript |

Send `task` as ASK, SUMMARY, CONCEPTS, COMPARE or STUDY. Include `question` and a `documents` array of one to five UUIDs. For a follow-up, pass `conversationId` with the same document IDs. A successful turn may be GROUNDED, PARTIAL, UNVERIFIED or INSUFFICIENT. The last two represent abstentions. Only checked answers carry citations.
