# FossEdit — current specification

**User setup:** no computer; RMX3834 phone running Android 15.

**Current sequence: stage 3 → 4 → 5.** Stage 1 passed the core phone checks. The stage-2 signed builds are available for separate tests. [Approved changes](APPROVED-CHANGES.md) override original timing. Continue through the whole roadmap in order without pausing for approval or phone results. Keep the phone-test record accurate for each build, and respect explicit feature dependencies.

## Read in this order

1. [Approved changes](APPROVED-CHANGES.md): the user's latest scope and dependency decisions.
2. [Rules for every stage](RULES.md).
3. [Stage index](stages/README.md), then [stage 4](stages/04-proxies.md) and applicable [storage](stages/03-projects-storage-recovery.md) and [timeline](stages/02-timeline-and-undo.md) requirements.
4. [PROGRESS.md](PROGRESS.md): implementation, build/test evidence, permissions and the phone-test gate.

## Current work and boundaries

Stage 3 extends saved edits and durable links with project management, private original-quality copies, backup/restore, relinking and safe, size-first cache cleanup. Stage 4 adds opt-in low-resolution editing proxies while normal exports keep using the originals. Recovery-copy features depend on working proxies. Pre-rendering is deferred until measurements justify it.

## Completed stage 1 scope

Only import a video, preview it, export to a **new MP4**, show honest progress, allow safe cancellation and show clear errors. Keep typed named actions. Do not build search, sorting, extra performance controls, projects, timeline editing, proxies, recovery, captions or AI in stage 1.

Use GitHub Actions for the APK build and provide phone-only download/install steps. The requested target is a **new public `FossEdit` repository**, using **only standard GitHub-hosted runners**. Audit the exact files for secrets/personal data, then ask again before uploading or running a remote build. Never upload keys, passwords or the user's videos. Do not claim an APK exists or works without actual build/test evidence.

## Preserved original and later stages

The complete original specification is preserved byte-for-byte at [stages/SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md). No original feature is dropped except for timing/scope explicitly superseded by the approved changes. The stage files retain the remaining requirements, including optional and experimental ones. The original is historical, not permission to override the newer approval.

The user confirmed the core RMX3834 test for stage 1 build #3. See `PROGRESS.md` for later evidence.
