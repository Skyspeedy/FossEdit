# Stage 15 — Background removal, optional AI search and auto-bleep

Read [RULES.md](../RULES.md). AI search is allocated here after stage 14; auto-bleep is allocated here after captions. Optional features remain optional.

## Original stage requirement
15. Green screen, on-device background removal

## Settings and search (design from the start)
- Optional AI search for plain-language requests, using the user's AI provider; off by default, only suggests existing actions, and works without it

## Sound effects and auto-bleep
- Auto-bleep (after captions): use word timestamps and an editable word list per language, show matches for review before applying, allow small timing adjustments, and optionally mask the word in captions

## Dependencies and boundaries

- Green screen and background-removal inference are different workloads. Check model/code licenses, download/storage costs, masks/edges, device compatibility and thermal load; keep the required removal path on-device.
- Optional AI search is suggestion-only, not the stage-19 edit-executing assistant. It may suggest only existing registered actions, respects provider/consent rules and cannot replace offline search.
- Auto-bleep uses project-persisted word timestamps/provenance. Plain-SRT-derived word timing remains visibly **estimated** and requires review/adjustment, not a claim of precise automatic ranges. Reuse stage-7 beep/silence insertion, preserve undo and never alter originals.

## Planned stage gate

Test green-screen/background-removal preview/export, edges and resource limits. Test AI-search-off/offline operation, suggestions restricted to existing actions and upload consent. Check language word lists, matches/false positives, timestamp corrections, caption masks and bleep timing. Record results, commit and wait for the phone test.
