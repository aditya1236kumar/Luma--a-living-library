# Reading analytics

After [normal setup](../README.md#start-luma-20-locally), sign in and open [Reading dashboard](http://localhost:5173/dashboard) from the reader menu or My library. Guests retain their local shelf snapshot. No analytics service, API key, model or background job is required.

1. Save a book. Reopen its bookmark and choose **Notes, bookmarks & sessions** and then **Sessions**. Enter local start and end times and, if known, the number of pages you read. Correct an existing session with **Edit**.
2. Choose Completed and supply a completion date to include a work in dated activity and annual challenges. An undated completion counts toward lifetime books and completion achievements.
3. Open **Set reading goals** on the dashboard. Save any combination of daily minutes, monthly pages and annual books. Blank fields remove their targets. The daily and monthly targets recur. The annual challenge applies to the displayed calendar year. Progress includes earlier activity in the same period.
4. Switch the charts between minutes, pages and books. Each has a table of the same periods. In the heatmap use Up and Down to move one day, Left and Right to move a week, or Home and End for the first and last date. The selected date has a text description.

## What counts

| Measure | Source and rule |
| --- | --- |
| Books | One per current FINISHED work, irrespective of editions. The library stores one progress record per work. It cannot count multiple rereads as separate finishes. |
| Pages | Sum positive `reading_sessions.pages_read` values. A page position may change when someone corrects a mistake or switches editions. It cannot establish how many pages they read. Older sessions retain unknown page counts. The dashboard reports coverage. |
| Time | Union of recorded session intervals across all the reader’s books. Overlaps count once. Neither timestamps on library edits nor percentage changes generate time. |
| Activity | A day with a positive session interval or at least one dated completion. Saving, rating and bookmarking alone do not count. |
| Streaks | Merge consecutive active local dates. A run through yesterday is still current until today ends. The longest run covers the entire retained history. |
| Charts | Trailing seven days and twelve calendar months including the current partial month. The heatmap covers 365 dates through today. Zero means no recorded value in that period. |
| Favorites | Up to five credited names and recognized genres ranked by distinct works marked favorite or rated at least four stars. Ties use name order. Missing metadata is omitted. Same-name authors can be combined. |
| Rating | Arithmetic mean across the reader’s current ratings, rounded to two decimals. Unrated books are excluded. |

The five achievements are derived from one coherent snapshot. Thresholds are one completion, ten completions, seven consecutive days at any time, 1,000 logged pages, and at least three completed classified works spanning at least three recognized genres. The service returns a set of stable identifiers. Refreshing cannot insert additional awards. Correcting or deleting source records can remove an achievement. No claim is made about when a threshold was first reached.

## Dates and intervals

The browser supplies its IANA region, such as `Asia/Kolkata`. The server validates the identifier and uses its own clock. Stored session timestamps are instants. A session includes its start and excludes its end. The calendar splits each merged interval at successive local midnights, which can be 23 or 25 hours apart. Page counts are attributed once to the last active date of each session. For a session ending exactly at midnight that is the preceding date. The actual page distribution within a session is unknown. Each session’s explicit page count is additive even if times overlap. Correct double-entered counts in the journal.

Completion dates are local calendar values. They do not shift when the reader travels. Changing device zone can rebucket sessions. The journal rejects nonexistent local times in a spring-forward gap. New entries use the earlier occurrence of a repeated fall-back time. Editing pages without changing the displayed time preserves the stored instant. Duration is measured from the recorded instants. Daily goals use whole minutes. Individual days are reported in whole seconds, so subsecond fractions may be lost when adding displayed totals.

## Implementation and verification

[Flyway V12](../backend/src/main/resources/db/migration/V12__reading_analytics.sql) adds two optional recurring targets on the reader and optional page counts on sessions. It completes missing credits and categories for the 20 bundled ISBNs using [existing editorial metadata](../frontend/public/catalog.json). The [analytics service](../backend/src/main/java/com/luma/analytics/AnalyticsService.java) reuses the year-specific unique constraint on `reading_goals`. The year is checked at save time. An old form cannot accidentally create a challenge in a new year.

| Session-protected HTTP endpoint | Contract |
| --- | --- |
| GET `/api/v1/me/analytics?zone=Asia%2FKolkata` | Summary, 366 daily buckets for leap-year accounting, goals, achievements, favorites, streaks and next local midnight |
| PUT `/api/v1/me/analytics/goals?zone=Asia%2FKolkata` | Replace targets in one transaction with `year`, `dailyMinutes`, `monthlyPages` and `annualBooks`. Use null to clear. Requires CSRF. |
| POST or PUT [journal sessions](library.md) | Optional positive integer `pagesRead` alongside `startedAt` and `endedAt`. The existing ownership and optimistic locking rules apply. |

Only the authenticated reader ID is used. Missing zone parameters default to UTC. The [UI](../frontend/src/features/analytics) uses reader- and zone-specific query keys, refreshes after edits and at the local date boundary, and loads Chart.js only for populated charts.

PostgreSQL groups completion dates, pages, ratings and favorites. Separate queries keep many-to-many credits and categories from multiplying times or book counts. The progress owner index and the session index beginning with progress ID support filtering. PostgreSQL `range_agg` merges intersecting intervals. [Calendar logic](../backend/src/main/java/com/luma/analytics/ReadingCalendar.java) merges historical date spans and splits elapsed time only within the recent window. The query count is independent of library size. The snapshot uses repeatable read so concurrent edits cannot mix totals from different versions. Recalculation still scales with the reader’s retained history. Production volumes have not been benchmarked.

Run the [database tests](../backend/src/test/java/com/luma/analytics/AnalyticsTest.java) from the backend directory with Docker available and the [frontend tests](../frontend/src/features/analytics/activity.test.ts) from the root.

```powershell
npm.cmd --prefix frontend test -- --maxWorkers=1
Set-Location backend
.\mvnw.cmd -B "-Dtest=AnalyticsTest,AccountTest" test
```

For a disposable native database, use [the isolated PostgreSQL instructions](../DATABASE.md). The tests use explicit dates and temporary readers. They exercise DST, midnight, leap day, overlaps, missing values, duplicate prevention, corrections, goal rollover, validation and reader isolation.
