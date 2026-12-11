# Alder — Project Context for AI Assistants

## What Alder is
Alder is a custom Android TV client for a user's Stremio account. The product goal is to make the Stremio add-on ecosystem comfortable to use from a TV remote, especially for family members who do not want to inspect technical stream names or configure playback manually.

The repository README describes existing behavior including:
- A one-action Play experience that automatically chooses a suitable source.
- Holding OK to open the manual source list.
- Retrying another source when playback fails, while attempting to preserve the playback position.
- Filtering sources the TV cannot decode.
- Plain-language stream preference presets.
- Multiple profiles, each associated with its own Stremio account.
- Continue Watching, library, intro skipping, next-episode behavior, and TV-oriented playback controls.

Treat the README as a description of intended/current product behavior, but verify the actual implementation before changing anything.

## Main product direction

### 1. Easy Mode / family-friendly operation
The app should remain usable by someone who only knows how to navigate with a TV remote and press Play.

Goals:
- Keep automatic source selection as the default path.
- Make the automatic choice reliable for the device and the user's selected quality/startup preferences.
- Retry sensible alternatives after playback failures without forcing users to understand technical release names.
- Keep manual source selection available for users who explicitly want it.
- Use clear, short, plain-language settings and error messages.
- Avoid adding extra steps to ordinary playback.
- Do not regress profile separation, watch history, or Continue Watching.

Important: automatic source selection and fallback behavior already appear in the README. Do not rebuild these from scratch. Audit the current implementation and identify specific gaps before proposing changes.

### 2. Catalogue and navigation performance
The user has reported that the app can feel slow or visually unfinished when browsing, particularly:
- Switching between tabs / sections.
- The large featured/hero poster taking too long to appear, sometimes showing a black or empty area first.
- Catalogue rows supplied by add-ons loading slowly.
- AIOMetadata and Watchly rows being especially slow in the user's setup.
- Metadata loading on both general/home rows and movie/show detail pages.

The user suspects that having many installed catalogue rows may contribute. This is a hypothesis, not a confirmed root cause.

Performance goal: make Alder feel fast and responsive without removing useful add-ons, rows, or functionality.

Investigate these separately:
- Time until the screen becomes interactive.
- Time until the first useful catalogue row appears.
- Per-row request latency and timeout behavior.
- Whether requests are duplicated or unnecessarily serialized.
- Number of simultaneously active requests and whether concurrency is bounded.
- Whether off-screen rows are fetched before they are needed.
- Pagination and page-size behavior.
- Cache hit rate, cache keys, TTL, and invalidation.
- Artwork loading, placeholders, image reuse, and image request priority.
- Compose state updates/recomposition and main-thread work.
- Cancellation of requests when navigating away or switching profiles.
- Whether detail-page metadata requests block the rest of the page.

Preferred UX:
- Show the screen shell and useful content quickly.
- Load visible/near-visible rows first; defer distant rows where appropriate.
- Let independent rows load independently.
- Show stable placeholders/skeletons rather than a black flash while artwork loads.
- Keep cached content available while refreshing it in the background where correctness permits.
- Ensure one slow or broken addon does not stall unrelated rows.
- Preserve predictable ordering and avoid duplicate rows/results.

## Existing user-reported issues to investigate
These are reports, not verified bugs or confirmed root causes:
1. UI lag or glitches when switching tabs.
2. Hero/featured poster sometimes appears late or briefly black.
3. Catalogue rows, especially AIOMetadata and Watchly, can load slowly.
4. Metadata loading on home/general rows and detail pages can be slow.
5. Earlier testing also raised concerns about sign-outs and inaccurate Continue Watching progress. Do not assume these are still reproducible; verify before prioritizing or changing sync/auth code.
6. A Webshare stream failed to load in earlier testing. Treat as a separate playback/provider issue unless evidence connects it to catalogue performance.

## Constraints and priorities
- Responsiveness and playback stability matter more than cosmetic additions.
- Avoid complicated user workflows.
- Do not silently drop catalogues to improve benchmark numbers.
- Do not make network work block the UI thread.
- Avoid risky changes to authentication, profile storage, watch history, and sync unless specifically required.
- Preserve Stremio/add-on compatibility.
- Prefer incremental, measurable fixes over a large rewrite.

## Upstream strategy
The user wants to keep benefiting from updates to the real upstream Alder repository while retaining custom changes in this fork.

Before changing upstream integration:
1. Confirm the actual upstream remote/repository and default branch from repository metadata or git remotes; do not infer it solely from a README link.
2. Inspect the fork's divergence and identify custom commits/features.
3. Document the intended merge/rebase workflow.
4. Keep local customizations isolated where practical and resolve conflicts deliberately.
5. Never force-push or overwrite the user's default branch as part of routine synchronization.

## How to work with the user
- The user is not an experienced Android developer and prefers straightforward explanations.
- Explain technical terms briefly and focus on practical impact.
- Do not ask the user to repeat details already in this document or current conversation.
- Before large or risky changes, explain what will change and why.
- Report exactly what was inspected, changed, built, and tested.
