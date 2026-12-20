# How Luma recommends books

Sign in and choose **Recommendations** from the reader menu or [Explore](http://localhost:5173/explore). [The recommendation page](http://localhost:5173/recommendations) starts with Luma’s 20 editorial selections. New readers see a labeled, varied selection. Use **Reading preferences** to choose genres, subjects and authors. Use full names separated by commas. Each field allows 12 entries of up to 100 characters. Dismiss a title to hide it across sections.

The history switch defaults to on. Switching it off stops using activity for ranking and keeps explicit preferences and dismissals. **Reset personalization** clears both lists and dismissals, disables history, and leaves library records alone. Saved works remain excluded in both modes. Turning history back on makes earlier activity eligible again.

## Data flow

```mermaid
flowchart LR
    PG[(PostgreSQL)] -->|Owner scoped| API[Spring session APIs]
    API -->|Preferences, exclusions and saved works| P[Private reader profile in React]
    L[Bundled collection] --> C[Candidate pool]
    O[Optional Open Library search] --> C
    P --> F[Exclude saved and dismissed works]
    C --> F
    F --> S[Section filters and weighted similarity]
    S --> D[Discount repetition]
    D --> R[Up to 12 picks with evidence]
    R -->|Edit, dismiss or reset| API
```

[The ranker](../frontend/src/features/recommendations/rank.ts) is a deterministic TypeScript function. It uses the signed-in library already loaded by the application. This keeps preferences and scoring independent of model availability and avoids a second copy of private reading data. No other reader’s behavior enters the calculation. No model generates explanations. A choice is explained by its strongest positive contribution before the diversity adjustment.

Choosing an expansion in the dropdown sends that author or subject through [the public discovery API](discovery.md). It adds up to 24 candidates to the current pool. Search uses the existing provider cache, request limits and abort signal. The status distinguishes live, cached and unavailable searches. Only the selected search term and public filters are required. External cover requests can disclose cover IDs. No expansion is selected by default.

Newly imported works retain up to 20 available subjects of at most 100 characters each, plus ordered authors. Older imports may lack this metadata. Bundled books supply editorial descriptions and genres. Live search records have no description and may have no subjects. Name equality cannot distinguish namesakes. An exact normalized title plus the first author, work ID and ISBN supply alternative exclusion keys. Inconsistent author credits, translations or changed titles can leave duplicates, and different works with identical titles and first credits can be merged.

## Scoring

1. Normalize text with Unicode NFKC, lowercase it and separate words at punctuation. Match complete author and subject labels. Never count a missing author as a match.
2. Give a candidate 12 points for a selected author and 8 for a selected genre or subject. A matching author on a saved work contributes 4 similarity points. Each shared subject adds 2, capped at three shared subjects. The descriptions contribute three times the cosine similarity of binary word sets. Ignore short words and common terms and require at least two common words.
3. Multiply each saved work’s similarity by its evidence weight. A favorite adds 3, a completion adds 2, partial progress adds 0.5, and four or five stars add 1 or 2. One or two stars override positive signals with −2 or −1. A dropped book without a favorite or high rating weighs −1. A wish-list entry alone carries no weight. The history source is saved progress and feedback. Session duration, private notes and document content are unused.
4. Sum contributions. Suppress nonpositive matches. When no positive history or choices exist, eligible editorial books with zero score form the cold start. A low rating can still suppress a match.
5. Choose the next item by dividing its score by `1 + 1.5 × prior author count + 0.55 × prior subject count`. Use first author and first subject for this step. Repeat until 12 items or exhaustion. Catalog order breaks ties. The weights are hand-set and scores have no probability interpretation.

| Section | Evidence required |
| --- | --- |
| Recommended for You | Combined score or labeled cold start |
| Because You Read | Similarity to completed works, with the actual title shown |
| More From Your Favorite Authors | A selected author or a matching credit on a favorite or highly rated title |
| Explore Something Different | A subject outside the positive profile, no shared positive authors and no similarity to negative signals |
| Similar Books | Similarity to a reader-selected reference from the collection or active signals, independent of preference weights |

The same title can qualify for multiple sections. Each visible list is deduplicated. A dismissal affects all sections. For example, after completing *Norwegian Wood*, a reader can see *The Wind-Up Bird Chronicle* because both credit Haruki Murakami. Completion alone never justifies saying the reader enjoyed it.

## Private API

[Controller](../backend/src/main/java/com/luma/recommendations/RecommendationController.java) and [transactions](../backend/src/main/java/com/luma/recommendations/PreferenceService.java) use the current session, CSRF protection on writes and account-scoped SQL. The client supplies no user ID. The [V11 migration](../backend/src/main/resources/db/migration/V11__recommendation_preferences.sql) adds unique, case-insensitive choices with account deletion cleanup.

| Method under `/api/v1/me/recommendations` | Behavior |
| --- | --- |
| GET | Read `history`, `genres`, `authors` and `dismissed` |
| PUT | Replace `history`, `genres` and `authors` atomically and preserve dismissal keys |
| POST `/dismiss` | Insert one to three aliases idempotently, up to 3,000 stored keys per reader |
| DELETE | Clear choices and switch off history atomically |

Profile edits are serialized per reader. The last committed edit wins. Reader-scoped frontend cache entries expire when unused. No private choices are written into guest storage.

## Ranking evaluation

The [executable evaluation](../frontend/src/features/recommendations/evaluation.test.ts) defines eight synthetic reader profiles and hand-selected relevant next books from [the real catalog](../frontend/public/catalog.json). Six profiles represent one completed five-star book each. Two use an explicit genre or author. Labels are withheld from the scorer. Each method excludes the seed book. Open Library is disabled for reproducibility.

Run after installing the frontend dependencies from the repository root.

```powershell
npm.cmd --prefix frontend test -- src/features/recommendations/evaluation.test.ts --reporter=verbose --silent=false
```

Measured on 20 December 2026. Each profile has equal weight.

| Method | Precision@3 | Recall@3 | nDCG@3 |
| --- | ---: | ---: | ---: |
| Catalog order | 0.0000 | 0.0000 | 0.0000 |
| Same genre in catalog order | 0.3333 | 0.5625 | 0.5484 |
| Weighted and diversified | 0.4167 | 0.8125 | 0.7984 |

Precision counts relevant results divided by three, including unfilled slots. Recall divides by the known relevant set size. Normalized discounted cumulative gain rewards early hits with `1 / log2(rank + 1)` and divides by the ideal score. The genre baseline uses the selected genre or seed genre and falls back to catalog order for an author-only request. The weighted ranker surfaced 12 distinct books across the eight top-three lists, covering 60% of the catalog.

*Norwegian Wood* ranked the other Murakami book first. *Frankenstein* missed both labeled science-fiction titles because the catalog labels it Classics and the summaries offered little overlap. *The Creative Act* found one of two nominated titles. A sparse catalog can leave fewer than three matches.

These are development diagnostics. The labels reflect editorial judgments, several are directly aligned with the scoring features, and unlisted books may also be relevant. The original catalog order happened to miss every target. These numbers cannot estimate real satisfaction or prove improvement for new users. No representative interaction dataset was available. Collaborative filtering remains deferred until there is genuine overlap between readers and a time-ordered holdout can measure improvement over the content baseline. At larger scale, benchmark browser scoring over long histories before increasing the candidate pool.
