# Stage 1 — Import, preview, export

**Approved for implementation, with the narrowed scope below.** Read [RULES.md](../RULES.md) and [APPROVED-CHANGES.md](../APPROVED-CHANGES.md). The separate post-audit approval covers reviewed stage-1 source/CI/debug-artifact upload and necessary audited build fixes. No private media/keys/passwords, production release or stage-2 implementation is approved.

## Original stage requirement
1. Import, preview, export

## Approved scope

- Import one user-selected local video without changing the original.
- Preview with play, pause and seeking.
- Export to a **new MP4**, never the input. Start with a supported SDR H.264/AAC path; show a clear unsupported-input/output error rather than silently changing quality or HDR color.
- Keep every feature behind typed named actions usable by buttons and a future assistant; do not add an AI integration now.
- Show honest progress/current step, safe cancel and clear actionable errors, including low-storage, unreadable-media and export failures.
- Prepare a GitHub Actions APK build, tests and beginner **phone-only** download/extract/install instructions. Ask before any source/artifact upload or remote build; never upload keys, passwords or the user's videos.

## Shared progress requirements retained
- Every long task (import, export, proxies, captions, model downloads, AI, conversion, backup, restore) uses one shared progress component
- Show a progress bar, percentage, current step, estimated time left when reliable, and cancel where safe
- Never fake progress: if the amount is unknown (for example, waiting for an online AI), show an animated bar with elapsed time and the current step
- Add it after the progress system works; build the progress system from stage 1

Only existing import/export tasks are implemented here. The optional mini game stays in stage 20. Background jobs/notifications are stage 5, not required by this narrowed stage: keep the editor visible during export; if interrupted/backgrounded, stop unfinished cancellable work safely, clean partial output where possible and clearly report what happened. A short final publishing step may finish atomically if already started: disable Cancel there and report the actual saved output, never a false "nothing saved" message. Never claim process-kill/reboot recovery in stage 1.

## Export formats and privacy
- MP4 (H.264 or H.265 with AAC) first, as the default

Stage 1 uses the H.264/AAC option, without advanced format/quality controls. Metadata removal/verification and release privacy basics remain mandatory before stage 10; test exports must not be described as metadata-clean before that work is verified.

## Implementation sequence

1. Check official docs and compatible pinned tool/library versions. Create an Android 8+ Kotlin/Compose app, GPL-3.0-or-later notices, a simple dark/accessibility/RTL-ready layout and translatable strings.
2. Add typed named actions, read-only source handling, Media3 preview and a separate temporary-file-to-new-local-file MP4 export pipeline (app-owned MediaStore output on modern Android). Keep long I/O off the UI thread and release resources; ordinary safety is not an extra performance-control feature.
3. Add progress/cancellation/error states, output cleanup and safe lifecycle interruption. Do not add search, sorting, project saving, timeline edits, proxies, recovery, captions, AI, benchmarks or performance settings.
4. Add automated tests/lint/CI and phone-only instructions. Record exactly what was and was not run; use the authorized GitHub no-reply author for local commits. Audit the files, then obtain the required post-audit approval before creating/uploading the new public `FossEdit` repository or using a standard GitHub-hosted build runner. After an approved upload/build, stop for the RMX3834 test.

## Acceptance checks

- Automated tests for action validation, task states/cancellation and safe input/output separation; Android lint and debug APK build in GitHub Actions.
- On the phone: import local supported video, play/pause/seek, export a new playable MP4, compare content/orientation/timing/A-V sync with preview and verify the original is unchanged.
- Test canceled pickers/exports, unreadable or unsupported media, low storage, interrupted/backgrounded export and reopening. Cancel/error must not be reported as success; warn if a provider refuses partial-file cleanup.
- Check large text, accessible labels/touch targets and RTL layout. Confirm no internet/account/key is needed inside the app.
- Record real build/phone results in `PROGRESS.md`; do not advance to stage 2 until the user has tested and approved it.
