# AI Coding Instructions for Alder

## Project identity
Alder is an Android TV client for Stremio, designed for use with a TV remote. It is not the official Stremio app and is not the Nuvio app. Read the existing README and inspect the current implementation before making assumptions.

## First steps in every task
1. Read `README.md`, this file, and the relevant documentation under `docs/`.
2. Inspect the actual code paths involved in the requested change. Trace data from source to UI before editing.
3. Check the current branch, working tree, recent commits, and existing tests/build tasks when working locally.
4. Identify whether the behavior already exists. Extend or fix it rather than creating a duplicate implementation.
5. Explain the likely cause and proposed minimal change before making broad architectural changes.

## Product principles
- Keep Alder simple and dependable for people using only a TV remote, including less technical and older family members.
- Prefer sensible automatic behavior and plain-language settings over exposing technical stream/add-on terminology.
- Preserve an escape hatch for experienced users where appropriate (for example, manually opening the source picker).
- Playback reliability and continuity are more important than adding visual effects or unnecessary features.
- Keep navigation responsive. Avoid blocking the UI while catalogues, artwork, metadata, or other network data load.

## Compatibility and upstream maintenance
- Preserve compatibility with Stremio accounts, installed add-ons, library data, and watch progress.
- Preserve the existing upstream relationship and make future upstream updates practical.
- Before importing upstream changes, inspect the diff and identify conflicts with Alder-specific behavior.
- Keep Alder-specific changes isolated and documented where practical. Do not overwrite custom behavior merely to make a merge easier.
- Do not change package IDs, signing configuration, update channels, release workflows, or account/data formats unless the task explicitly requires it.
- Do not commit secrets, signing keys, local.properties, tokens, private add-on URLs, or personal account data.

## Performance work
- Measure or instrument before optimizing. Establish a baseline for cold start, warm start, tab switching, first-row display, and scrolling where possible.
- Investigate network latency, request duplication, concurrency, pagination, caching, image loading, Compose recomposition, and main-thread work separately.
- Use bounded concurrency and avoid launching duplicate requests for the same catalogue.
- Use cache keys that include every input that changes the response (such as addon URL/configuration, catalog ID, type, filters, and language when applicable).
- Give caches explicit lifetimes and invalidation rules. Avoid stale data and unbounded memory growth.
- Render useful UI progressively; one slow row or artwork request must not block unrelated content.
- Preserve cancellation when users leave a screen or switch profiles.
- Do not solve slow loading merely by silently removing user-installed catalogues or reducing functionality.

## Correctness and safety
- Preserve watch progress, Continue Watching, profile isolation, and sign-in state.
- Treat sync and migration changes as high risk. Back up or preserve existing data and avoid destructive rewrites.
- Handle failed, empty, timed-out, and malformed add-on responses gracefully.
- Do not log access tokens, private addon URLs, credentials, or personal data.
- Keep changes focused. Avoid unrelated refactors and dependency upgrades.

## Testing and delivery
- Run the narrowest relevant unit tests first, then the appropriate Gradle compile/build task.
- If a test or build cannot be run, say so explicitly; never claim it passed.
- Include files changed, behavior changed, tests/builds run, and remaining risks in the final summary.
- For performance changes, report before/after measurements when available.
- Prefer small, reviewable commits. Do not push directly to the default branch unless explicitly requested.
