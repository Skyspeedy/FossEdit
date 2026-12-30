# Android Video Editor: Project Spec

## How to use the split

1. Read [the current specification](../SPEC.md), [approved changes](../APPROVED-CHANGES.md) and [shared rules](../RULES.md) before any stage.
2. Read only the active numbered stage and any earlier cross-cutting requirements it depends on. Do not implement later stages.
3. Check [PROGRESS.md](../PROGRESS.md) for approval, unresolved conflicts, test evidence, and the next gate.

[SPEC.md](../SPEC.md) is the current entry point. [SPEC-ORIGINAL.md](SPEC-ORIGINAL.md) preserves the entire original byte-for-byte. [APPROVED-CHANGES.md](../APPROVED-CHANGES.md) records the user's explicit overrides; these take precedence over the original timing and older planning proposals. Remaining original requirements, including optional/experimental features, are retained. Only signing setup and 2A are active; pushes and remote builds need separate permission.

Confirmed user setup: **no computer; RMX3834, Android 15**. Phone RAM, available storage, ABI, codecs, and thermal behavior have not been measured. Use capability checks, not assumptions about the model number.

## Stages

| Stage | File | Scope, including allocated extra sections |
| --- | --- | --- |
| 1 | [Import, preview, export](01-import-preview-export.md) | Only named actions, one-video import/preview/new MP4, progress/cancel and clear errors |
| 2 | [Timeline, saving and shared controls](02-timeline-and-undo.md) | Basic project saving, persistent undo, timeline/handles/rolling cuts; shared search/sorting and extra performance controls |
| 3 | [Projects, storage and relinking](03-projects-storage-recovery.md) | Full autosave/project management, cache management, storage choices, backup/relinking; no recovery copies yet |
| 4 | [Proxies](04-proxies.md) | Low-resolution editing copies; export from originals |
| 5 | [Export controls and recovery](05-export-controls.md) | File details/sliders/formats/HDR/lossless limits, background export, and recovery copies only after working proxies |
| 6 | [Transforms and transitions](06-transforms-transitions.md) | Spatial/time edits, backgrounds, transitions and cut-change handling |
| 7 | [Audio and sound effects](07-audio-sound-effects.md) | Basic audio editing, bundled/imported sounds and manual bleep |
| 8 | [Overlays](08-overlays.md) | Draggable, timed text/image/video layers |
| 9 | [Text styles](09-text-styles.md) | Fonts, styling, animation and presets |
| 10 | [Early public release](10-early-release.md) | Licensing/privacy/signing basics finished before publication; metadata removal, Reduce lag and tutorial |
| 11 | [Keyframes and advanced audio](11-keyframes-advanced-audio.md) | Diamond keyframes; proposed home for the after-stage-10 audio and speed-curve work |
| 12 | [Effects and scope](12-effects-and-scope.md) | Color, filters, LUTs, masks, blends, effects and explicit time/layer scope |
| 13 | [Captions, templates and content](13-captions-templates-content.md) | Caption editing/project word timestamps with estimated labels for plain SRT; templates/review/content after stage 12 |
| 14 | [Caption sources](14-caption-sources.md) | On-device/own-computer/API/chatbot transcription; only captions' required audio preparation, not general audio export |
| 15 | [Background removal and caption follow-ups](15-background-removal-search-bleep.md) | Green screen/removal; proposed home for after-stage-14 AI search and after-captions auto-bleep |
| 16 | [Finished-video import](16-finished-video-import.md) | Audio/subtitle extraction, cut detection and frame saving |
| 17 | [Experimental text recovery](17-experimental-text-recovery.md) | Burned-in text to editable layers, OCR and background-fill preview |
| 18 | [Thumbnail maker](18-thumbnail-maker.md) | Still-image composition and PNG/JPEG output |
| 19 | [Optional AI assistant](19-ai-assistant-conversion.md) | Action tools, approvals, modular instructions and optional AI-assisted text-format conversion |
| 20 | [Final release](20-final-release.md) | Release documentation, licensing, signing and support; proposed late home for the optional mini game |
| Last, optional | [Optional final extras](LAST-OPTIONAL.md) | Extra export formats and camera-original check, only after numbered stages |

The allocations to stages 11, 13, 15 and 20 place otherwise unnumbered additions after their stated prerequisite without making optional features mandatory. Optional online sound search remains later than the initial stage-7 offline set. The approved dependency decisions are recorded in [PROGRESS.md](../PROGRESS.md); this approval stops at 2A.

## Current approved build order for extra sections
The numbered stages still set the order, with the explicit approved changes:
- Stage 1: named actions and honest shared progress/cancel, only for the import/preview/new-MP4 workflow
- Stage 2A: basic projects, durable read links, trim/split/join/reorder/delete, persistent undo/redo and compatible updates
- Stage 2B: duplicate, zoom, snapping and rolling cuts; 2C: search, sorting, preview controls and caching. Test each separately. Defer pre-render until measurements justify it.
- Stage 3: full projects/autosave, storage choices, project backup and relinking
- Stage 4: working proxies; test them before recovery copies
- Stage 5: recovery copies after proxies; video details, quality sliders, formats (MP4 first), background export
- Before the stage 10 early release: licensing/privacy/signing basics, metadata removal, "Reduce lag", tutorial
- After stage 10: advanced audio and speed curves
- After stage 12: templates and sharing for review
- Stages 13–14: persist word timestamps/provenance; label plain-SRT word timing estimated
- Stage 14: only the audio export/chunk preparation needed by captions; general audio export stays optional/last
- After stage 14: AI search
- Last and optional: extra export formats, camera-original check

## Original requirement coverage

Line numbers refer to the unchanged 224-line [original snapshot](SPEC-ORIGINAL.md), not the new entry-point `SPEC.md`. The snapshot retains every original line. The table traces active requirements after the user's approved timing replacements; old headings/build-order wording no longer override approval. The exact chatbot prompt is unchanged.

| Original source lines | Destination |
| --- | --- |
| 1, 21, 49–59 | This index, with timing superseded explicitly by `../APPROVED-CHANGES.md` |
| 3, 5–6, 8–19, 212–224 | `../RULES.md` |
| 22, 192–195, 200 | Stage 1; background line 196 is stage 5 under the approved narrow scope |
| 23, 61–73, 75, 78–84, 115–121, 183–187 | Stage 2; performance start moves here and basic project saving is added |
| 24, 87–90, 97 | Stage 3; recovery lines 91–96 move to stage 5 after working proxies |
| 25 | Stage 4 |
| 26, 91–96, 123–127, 138–139, 141, 196 | Stage 5; the basic MP4 default is also in stage 1 |
| 27, 188 | Stage 6 |
| 28, 202–209 | Stage 7 |
| 29 | Stage 8 |
| 30 | Stage 9 |
| 31, 76–77, 103, 142–146 | Stage 10 |
| 32, 148–157 | Stage 11 |
| 33, 189–190 | Stage 12; the timeline/effect heading is repeated |
| 34, 98–102, 104, 106–113, 159–168 | Stage 13; the storage heading is repeated |
| 35–41 | Stage 14, including every caption source and the exact prompt |
| 42, 85, 210 | Stage 15; relevant section headings are repeated |
| 43 | Stage 16 |
| 44 | Stage 17 |
| 45 | Stage 18 |
| 46, 170–181 | Stage 19; conversion safeguards are also in `../RULES.md` |
| 47, 197–199 | Stage 20; the progress heading and line 200 are repeated |
| 129–136, 140 | `LAST-OPTIONAL.md`; the export heading is repeated |

## Documentation and feasibility checks

Official sources reviewed on **2026-12-30** for planning, not as proof the app works. Recheck exact stable library versions, licenses and API requirements when implementation starts.

- [Media3 Transformer overview](https://developer.android.com/media/media3/transformer): uses MediaCodec and OpenGL; its documented API minimum is below this project's Android 8 minimum.
- [Transformer supported formats](https://developer.android.com/media/media3/transformer/supported-formats): device codecs constrain formats; HDR editing requires Android 13+ and suitable encoding support; HDR-to-SDR tone mapping has separate requirements. It does not provide a universal bundled software-decoder fallback.
- [Transformer transformations](https://developer.android.com/media/media3/transformer/transformations): H.264/AAC output, transmuxing and trim optimization; MP4 edit-list trimming can retain supposedly removed footage and is a privacy/compatibility risk.
- [Android foreground-service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout): apps targeting Android 15+ face background time limits for relevant service types; uninterrupted background execution cannot be guaranteed.
- [Long-running WorkManager tasks](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running): foreground-service requirements apply; Android 16 also introduces relevant job-quota considerations.
- [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files): system-owned pickers, user-granted file access, and persistable URI grants; moved/deleted files still need relinking.
- [GitHub Actions artifact download](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts): supports the phone-browser build-download workflow; artifacts expire and are not permanent releases.
- [F-Droid inclusion policy](https://f-droid.org/docs/Inclusion_Policy/): source builds, FLOSS toolchains/dependencies, legal review and anti-features; a GitHub-built APK alone is not F-Droid inclusion. Current policy also has a public-development-history criterion with exceptions.
- [whisper.cpp upstream documentation](https://github.com/ggml-org/whisper.cpp): Android support, benchmarking, quantization and model memory requirements; actual speed and total app memory on this phone remain untested.
