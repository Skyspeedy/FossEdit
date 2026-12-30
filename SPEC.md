# FossEdit — current specification

**User setup:** no computer; RMX3834 phone running Android 15.

**Current sequence: stage 2A → 2B → 2C.** Stage 1 passed the core phone checks. [Approved changes](APPROVED-CHANGES.md) override original timing. The user authorized private setup of two test-only GitHub Actions environment secrets and gave standing approval for continued audited work. Continue in order without pausing for approval or phone results. Keep the phone-test record accurate for each build.

## Read in this order

1. [Approved changes](APPROVED-CHANGES.md): the user's latest scope and dependency decisions.
2. [Rules for every stage](RULES.md).
3. [Stage index](stages/README.md), then the active part of [stage 2](stages/02-timeline-and-undo.md).
4. [PROGRESS.md](PROGRESS.md): implementation, build/test evidence, permissions and the phone-test gate.

## Current work and boundaries

First establish one stable test signer, separate from all future release signing. Then build 2A: projects with durable read access, handling missing originals, trim, split, join, reorder, delete, persistent undo/redo, and update-compatible project data. Follow with 2B (duplicate, zoom, snapping, rolling cuts) and 2C (search, sorting, preview controls, caching). Pre-rendering is deferred until measurements justify it.

## Completed stage 1 scope

Only import a video, preview it, export to a **new MP4**, show honest progress, allow safe cancellation and show clear errors. Keep typed named actions. Do not build search, sorting, extra performance controls, projects, timeline editing, proxies, recovery, captions or AI in stage 1.

Use GitHub Actions for the APK build and provide phone-only download/install steps. The requested target is a **new public `FossEdit` repository**, using **only standard GitHub-hosted runners**. Audit the exact files for secrets/personal data, then ask again before uploading or running a remote build. Never upload keys, passwords or the user's videos. Do not claim an APK exists or works without actual build/test evidence.

## Preserved original and later stages

The complete original specification is preserved byte-for-byte at [stages/SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md). No original feature is dropped except for timing/scope explicitly superseded by the approved changes. The stage files retain the remaining requirements, including optional and experimental ones. The original is historical, not permission to override the newer approval.

The user confirmed the core RMX3834 test for stage 1 build #3. See `PROGRESS.md` for later evidence.
