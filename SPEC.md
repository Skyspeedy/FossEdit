# FossEdit — current specification

**User setup:** no computer; RMX3834 phone running Android 15.

**Current stage: 7A.** Stage 1 passed the core phone checks. Stages 2–5 have signed builds and Android 15 emulator checks. [Approved changes](APPROVED-CHANGES.md) override original timing. Continue through the whole roadmap in order without pausing for approval or phone results. Keep the phone-test record accurate for each build, and respect explicit feature dependencies.

## Read in this order

1. [Approved changes](APPROVED-CHANGES.md): the user's latest scope and dependency decisions.
2. [Rules for every stage](RULES.md).
3. [Stage index](stages/README.md), then [stage 7](stages/07-audio-sound-effects.md) and the completed [stage 6](stages/06-transforms-transitions.md), plus applicable [export and recovery](stages/05-export-controls.md), [proxy](stages/04-proxies.md), [storage](stages/03-projects-storage-recovery.md) and [timeline](stages/02-timeline-and-undo.md) requirements.
4. [PROGRESS.md](PROGRESS.md): implementation, build/test evidence, permissions and the phone-test gate.

## Current work and boundaries

Stage 6 framing, time edits and transitions have a passing Android 15 emulator check. Physical phone results remain pending. The current work refreshes editor navigation and starts Stage 7 with offline sound previews. Insertion, mixing, imported audio, voiceover and manual bleep remain in Stage 7. Keep preview and MP4 edits aligned. Normal exports keep using originals. Preserve project links, private copies, protected recovery, backups and history. Pre-rendering is deferred until measurements justify it.

## Completed stage 1 scope

Only import a video, preview it, export to a **new MP4**, show honest progress, allow safe cancellation and show clear errors. Keep typed named actions. Do not build search, sorting, extra performance controls, projects, timeline editing, proxies, recovery, captions or AI in stage 1.

Use GitHub Actions for the APK build and provide phone-only download/install steps. The requested target is a **new public `FossEdit` repository**, using **only standard GitHub-hosted runners**. Audit the exact files for secrets/personal data, then ask again before uploading or running a remote build. Never upload keys, passwords or the user's videos. Do not claim an APK exists or works without actual build/test evidence.

## Preserved original and later stages

The complete original specification is preserved byte-for-byte at [stages/SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md). No original feature is dropped except for timing/scope explicitly superseded by the approved changes. The stage files retain the remaining requirements, including optional and experimental ones. The original is historical, not permission to override the newer approval.

The user confirmed the core RMX3834 test for stage 1 build #3. See `PROGRESS.md` for later evidence.
