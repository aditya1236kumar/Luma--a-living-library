# Contributing to Luma

Start with the [local setup](README.md#start-luma-20-locally), [architecture](ARCHITECTURE.md) and [engineering standards](AGENTS.md). Keep a change focused on one user-visible outcome or one reproducible engineering problem. Use [private reporting](SECURITY.md) for possible security defects.

## Pick the right project

- Work on the React application in `frontend/` and the Java 25 API in `backend/`. The root npm lockfile belongs to the earlier Netlify application.
- Branch from a clean checkout. For example, run `git switch -c fix/library-pagination`. Inspect `git status --short` before and after a change.
- Reproduce defects with a small failing test. Record the expected result, actual result and relevant versions. Use synthetic accounts and original or licensed sample documents.
- For a feature, describe the request flow, who owns the data and what happens on failure. Check [the roadmap](ROADMAP.md) before introducing a new service or provider.

## Implementation conventions

Keep React components near their feature. Use accessible names, keyboard controls and clear loading, empty and failure states. Verify both themes and a narrow viewport. Keep curated books distinguishable from live results. Cancel obsolete searches.

In Spring, keep HTTP DTOs and validation at the boundary. Put transactions around business changes and scope private queries to the authenticated reader. Include a test showing what happens if a second reader supplies the first reader’s identifier. Avoid holding a database transaction open while calling external services.

Add the next numbered migration under [db/migration](backend/src/main/resources/db/migration). Preserve applied migrations. Test an empty database and an upgrade with representative rows. Document constraints, indexes and compatibility with the previous application version in [DATABASE.md](DATABASE.md).

## Before opening a pull request

1. Run the [standard checks](README.md#testing) and the relevant [browser or integration suite](TESTING.md). Use an isolated database. The smoke test interrupts its database.
2. If dependencies change, run npm in the correct package directory. Regenerate the Maven tree with the [documented command](docs/setup.md#verify-a-clean-checkout). Inspect lockfile changes. Explain why the extra dependency is needed.
3. Update affected guides and [DEVELOPMENT.md](DEVELOPMENT.md). Include source data and reproduction steps for benchmark or model claims. Label mocks and sample data in screenshots.
4. Run `git diff --check` and inspect `git diff --cached` before committing. Exclude environment files, keys, generated builds, uploaded text and personal data.
5. In the pull request, state the problem, design choice, validation results, checks skipped and remaining risks. Include screenshots for UI changes and a rollback plan for data or deployment changes. Publishing and paid provisioning require separate approval.
