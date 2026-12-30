# Stage 2 — Timeline, basic saving, persistent undo and shared controls

Read [RULES.md](../RULES.md). The user confirmed the stage-1 core test and approved **stable test signing, then 2A, 2B and 2C**. Keep the phone checks separate, proceeding without waiting per the [current approval](../APPROVED-CHANGES.md).

## Current split (overrides the original combined timing)

1. **Signing first:** one stable test signer in a main-only GitHub Actions environment, public fingerprint check, phone setup and encrypted backup. Never use the future release key here.
2. **2A:** basic projects, read-only persisted original grants across phone restarts, missing-file handling, trim handles, split, join, long-press reorder, delete and transactional saved undo/redo. Project format versions, migration tests and safe rejection of unknown versions are required. Preview and export the same timeline. Test updates without uninstalling.
3. **2B:** duplicate, zoom, snapping and rolling cuts (including junction dragging); transition tools remain stage 6.
4. **2C:** shared search and sorting, extra preview/performance controls and caching. Pre-rendering is deferred beyond this schedule unless measurements show it is needed.

## Original stage requirement
2. Timeline: trim, split, join, long-press reorder, duplicate, delete, zoom, snapping, undo/redo

## Approved additions and timing

Add basic project save/open with durable edit state and media references so undo survives restart/crash. Save changes transactionally with the journal; full autosave/project management still grows in stage 3. Project data must support persistent per-word timestamps and timing provenance when captions arrive; plain SRT-derived word timing is labeled **estimated**. This is project-format planning, not permission to build captions early.

Search, sorting and extra performance requirements move here from stage 1 by explicit approval. Apply future-feature rules when those features exist, without building them early.

## Performance (2C)
- Adjustable preview resolution and frame rate
- Background caching of thumbnails and waveforms
- Refresh stale caches after edits; defer optional pre-render until supported by measurements
- Hardware decoding/encoding and GPU effects, with fallbacks
- Load only what's near the playhead; release unused memory
- No heavy work on the UI thread; avoid needless redraws
- Pause proxy and caption jobs during playback
- Auto mode: choose settings from RAM, codec support, free storage and a short speed test, not a list of phone models
- Lower preview load if frames drop or the phone overheats; I can override every setting
- Check cache size against free storage
- Measure lag, memory and dropped frames before and after changes
- Exports keep the quality I selected

## Settings and search (2C)
- Search is available on every screen and in every list and picker: projects, media, clips, captions, text, fonts, stickers, audio, effects, filters, transitions, presets, models, providers, thumbnail maker, tools, settings and help
- Search the current screen first, with an option to search the whole app
- Use one shared search and sorting component, so behavior is the same everywhere and new screens include it
- Sort every list A to Z or by last used; keep usage history on-device, with a clear button
- Offline search with typo tolerance, related words and translated names (for example, "cut" finds Trim and Split; "green screen" finds Chroma key)
- Keep search names and related words with each named action, so new features are searchable
- Results open the tool or setting directly

Search/sorting applies to FossEdit-owned UI; Android/system/provider pickers retain their own behavior. The Reduce lag master/mixed/restore UI is due before stage 10; optional AI search is after stage 14.

## Persistent undo and redo
- Keep undo/redo after the app is closed, restarted or crashes
- Save only each change (before and after values), never a copy of the video or a full project each time
- Treat history as project data, not cache: "Free up space" must not delete it
- Show a readable history list; configurable limit and a clear-history button
- Keep deleted clips recoverable while they remain in history (originals are never deleted)
- Don't include history in shared files unless I choose to

## Timeline handles and effect scope
- (Stage 2) Selecting a segment shows draggable bracket handles to shorten it or restore/extend it, limited to the source footage
- (Stage 2) Between clips is a junction button: tap to add or edit a transition (stage 6)
- (Stage 2) Long-press and drag the junction to move the cut: one clip lengthens as the other shortens, total length unchanged, limited by available footage
- Keep these separate from long-press on a clip (reorder); use large touch targets, haptic feedback, a time readout, preview frames, snapping and undo

## Dependencies and boundaries

- Basic project saving here is approved, resolving the persistent-history dependency without postponing undo to stage 3. Preserve history and future word-timing provenance through subsequent migrations.
- The junction/rolling-cut interaction belongs here, but transition creation/editing is stage 6. Do not present a stage-2 placeholder as a working transition tool. Stage 6 also handles transitions made invalid by moving a cut.
- Keep every operation typed, named, searchable and non-destructive; grow shared progress/performance mechanisms where applicable.

## Planned gates

- **2A:** test basic save/open, persisted read access after reboot, missing sources, source-bound trim restoration, split/join/reorder/delete, output parity and undo/redo after restart/crash. Verify delta history is neither video copies nor cache; check upgrades preserve old data and the test signing identity.
- **2B:** test duplicate, rolling cuts, snapping and zoom. **2C:** test shared search/sorting/history clear and preview/cache controls with before/after measurements. Record results, commit and provide a phone checklist for **each** part.
