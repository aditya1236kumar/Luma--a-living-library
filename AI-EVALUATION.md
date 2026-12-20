# Ask Luma · local RAG evaluation

The [dataset](backend/src/test/resources/research.json) consists of four original, fictional one-page research notes, four answerable questions and two unsupported questions. It is authorized development material. This is a small diagnostic run. We used these questions while tuning attribution and the prompt. Results on this set cannot estimate accuracy on new material, long PDFs, comparisons or adversarial documents.

[The Java runner](backend/src/test/java/com/luma/ai/ResearchEvaluationTest.java) inserts one extracted passage per note into an isolated test database. It uses Spring AI with actual local models and ranks the four notes using PostgreSQL and pgvector. No mocked model or canned answers are used. It exercises indexing and question answering through transcript persistence. File upload, extraction, browser rendering and network transfer to the browser are outside these timings.

## How to interpret the measurements

This is a Phase 8 snapshot. The [retrieval service](backend/src/main/java/com/luma/ai/ResearchService.java) selects authorized chunks and [Evidence](backend/src/main/java/com/luma/ai/Evidence.java) controls attribution. The test stores zero-based document indices. The markers visible to a reader are one-based positions in the supplied context. A citation to the first passage can therefore refer to a different document on every turn.

For each answerable case, check whether the gold index is in the first two ranked indices. Check emitted source indices against the gold index and read each claim against the note. The runner’s fact check alone cannot establish groundedness. For unsupported questions, require an INSUFFICIENT outcome and no citations. One unsupported question retrieved a relevant note about the expedition, yet that note did not identify its captain. This distinguishes finding the topic from finding an answer.

## Measurements

| Measure | Result | Definition |
| --- | --- | --- |
| Retrieval Recall@2 | 4 / 4 | The single gold passage occurs in the first two results for each answerable question. |
| Citation accuracy | 4 / 4 | Each emitted citation points at the expected document and supports the answer. |
| Answer groundedness | 4 / 4 | Manual review of the four returned answers against the cited excerpts found no unsupported factual claims. Abstentions are excluded. |
| Answerable coverage | 4 / 4 | Returned an answer containing the expected fact. |
| Insufficient context | 2 / 2 | Both unsupported questions returned INSUFFICIENT without citations. |
| Mean retrieval latency | 52.3 ms | Query embedding, scoped SQL ranking and context filtering across all six requests. |
| Mean end-to-end latency | 1,815.5 ms | Server-side wall time from entry into the research service through response persistence and usage recording. |

| Case | Expected fact | Ranked sources in order | Delivered answer or outcome | Retrieval ms | Total ms |
| --- | --- | --- | --- | ---: | ---: |
| Rowan nests | 47 | Rowan, Kite | 47 [1] | 107 | 2798 |
| Kite survey boat | sailboat | Kite, Rowan | The Kite expedition used a sailboat for its Cedar Lake survey. [1] | 73 | 2970 |
| Plum trees | 82 | Orchard | 82 plum trees [1] | 34 | 1608 |
| Dome covering | copper | Observatory | The copper panels cover the dome at the Ember observatory. [1] | 33 | 1353 |
| Opera composer | absent | None | INSUFFICIENT | 34 | 55 |
| Kite captain’s name | absent | Kite | INSUFFICIENT | 33 | 2109 |

Each [1] refers to that question's first passage on page 1. The [raw results](docs/evaluation-results.json) use zero-based document positions. The boolean `factPresent` checks a substring and is only a diagnostic. It does not independently prove factual support. The final assessment compares claims against the source texts. The opera question stopped at the similarity threshold. The captain question passed retrieval and required an abstention despite topical overlap.

In the [first run](docs/evaluation-baseline.json), Recall@2 was also 4/4. The small language model omitted or supplied invalid numbered references on all four answerable cases. The server withheld all four, so citation precision and answer groundedness were undefined. One unsupported question returned INSUFFICIENT, and one returned UNVERIFIED. The revised approach asks the model for concise source wording and accepts unique lexical attribution when explicit markers are absent. Explicit invalid markers still fail. A unique lexical match is not a proof of entailment.

## Reproduce

Use the [local model setup](docs/research.md#local-cpu-option) with both servers running. This run used Java 25, PostgreSQL 17 with pgvector, an Intel Core i3-4005U CPU, two inference threads, all-minilm with 384 dimensions and Qwen 2.5 0.5B. Model digests are pinned in [the download script](infrastructure/local-research.mjs). Both endpoints use loopback. The run used temperature zero, a maximum of 128 output tokens, a cosine cutoff of 0.35 and K of 2. The application defaults to K of 6. The evaluation uses a warm embedding call before indexing. Requests run once each in the listed order. Startup, indexing, model loading and the final rollback are not included. Timings and model wording may vary.

With Docker available, run from the repository root in PowerShell.

```powershell
Set-Location backend
.\mvnw.cmd -B "-Dluma.eval=true" "-Dtest=ResearchEvaluationTest" test
Get-Content target/research-results.json
```

For an isolated native PostgreSQL test instance, follow [database setup](DATABASE.md) and pass `"-Dluma.test.localPort=55433"` with the isolated database credentials. Use only disposable test data. The evaluation runs inside a rollback-only test transaction. The job consumer must never be pointed at a production database during testing.

The regular test suite uses controlled provider doubles to exercise authorization, malformed references, missing evidence, history, quotas, cleanup and provider failure without downloading a model or transmitting user data.

## What to test next

Freeze a separate holdout set before changing prompts. Include multi-page sources with repeated terms, conflicting documents, injected instructions, answers split across chunks and plausible questions with missing facts. Track abstentions on answerable questions alongside citation precision. Otherwise a model can appear highly precise by withholding most answers. Report cold and warm latency distributions separately on a larger run.
