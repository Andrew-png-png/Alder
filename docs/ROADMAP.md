# Alder Development Roadmap

This is an investigation and prioritization document, not a claim that the listed work is already implemented. Update status only after inspecting code and testing the behavior.

## Priority 0 — Establish a reliable baseline
- [ ] Record the current default branch and upstream remote.
- [ ] Identify the current Gradle build/test commands and confirm a clean baseline build.
- [ ] Reproduce tab-switching lag on a representative Android TV device/emulator.
- [ ] Measure time to first useful content and time to first visible artwork.
- [ ] Record catalogue count and per-addon latency for the user's AIOMetadata/Watchly setup.
- [ ] Check logs/profiling for duplicate requests, main-thread work, and failed/cancelled calls.

## Priority 1 — Catalogue loading and navigation
- [ ] Trace the home/catalogue request pipeline from UI to repository/network layer.
- [ ] Determine whether rows are fetched serially, concurrently, or redundantly.
- [ ] Prioritize visible rows and defer distant/off-screen rows where appropriate.
- [ ] Add bounded concurrency and per-row failure/timeout isolation if needed.
- [ ] Deduplicate in-flight requests for identical catalogue requests.
- [ ] Review cache keys, TTLs, invalidation, and stale-while-revalidate behavior.
- [ ] Ensure changing profile/add-on configuration cannot display another profile's cached data.
- [ ] Avoid blocking tab navigation on catalogue completion.
- [ ] Test with many rows and with slow, empty, failing, and timed-out add-ons.

## Priority 2 — Artwork and hero responsiveness
- [ ] Trace hero/featured artwork loading and identify why a black/empty flash occurs.
- [ ] Preserve the previous/placeholder artwork until the new image is ready.
- [ ] Reuse image requests/cache entries where safe.
- [ ] Avoid reloading the same artwork unnecessarily during tab changes.
- [ ] Check image sizing, decoding, memory use, and request priority.
- [ ] Verify scrolling and focus behavior remain smooth.

## Priority 3 — Easy Mode / playback automation
- [ ] Audit existing automatic source ranking and selection before editing it.
- [ ] Verify ranking respects device decoding/display capabilities and user preferences.
- [ ] Test fallback after timeout, playback error, no video, and early buffering.
- [ ] Verify fallback resumes at the correct playback position when possible.
- [ ] Keep manual source selection accessible without making it part of the default flow.
- [ ] Ensure explanations and settings use plain language.
- [ ] Test common source types and devices; do not assume one ranking works for every TV.

## Priority 4 — Regression checks for account and playback state
- [ ] Verify profile isolation and sign-in persistence.
- [ ] Verify watch progress and Continue Watching after normal playback, app restart, and profile switch.
- [ ] Keep sync/migration changes separate from catalogue performance work.
- [ ] Re-test provider-specific failures separately from general playback.

## Priority 5 — Upstream maintenance
- [ ] Confirm the canonical upstream remote and current default branch.
- [ ] Compare upstream changes before merging.
- [ ] Keep Alder-specific customizations documented and easy to identify.
- [ ] Merge in small, reviewable increments and run regression tests after each merge.

## Definition of done for performance work
- The app remains navigable while catalogues are loading.
- One slow add-on does not block unrelated rows.
- No useful catalogues are silently removed.
- No duplicate rows or cross-profile data leaks are introduced.
- Before/after measurements are recorded where practical.
- Relevant Gradle tests/builds pass, or any inability to run them is clearly reported.

## Definition of done for Easy Mode work
- The ordinary path remains simple: navigate to a title and press Play.
- Automatic selection and fallback behave predictably on supported devices.
- Manual selection remains available when explicitly requested.
- Existing Stremio account, add-on, library, and watch-progress behavior is preserved.
