# FossEdit — current specification

**User setup:** no computer; RMX3834 phone running Android 15.

The user has approved **stage 1 only**, with the changes in [APPROVED-CHANGES.md](APPROVED-CHANGES.md). These approved changes take precedence over the original stage timing. A separate **post-audit approval** now authorizes the reviewed stage-1 public source/CI upload and necessary audited build fixes; it does not authorize private media/keys/passwords, a production release or work on stage 2.

## Read in this order

1. [Approved changes](APPROVED-CHANGES.md): the user's latest scope and dependency decisions.
2. [Rules for every stage](RULES.md).
3. [Stage index](stages/README.md), then the active stage: [stage 1](stages/01-import-preview-export.md).
4. [PROGRESS.md](PROGRESS.md): implementation, build/test evidence, permissions and the phone-test gate.

## Approved stage 1

Only import a video, preview it, export to a **new MP4**, show honest progress, allow safe cancellation and show clear errors. Keep typed named actions. Do not build search, sorting, extra performance controls, projects, timeline editing, proxies, recovery, captions or AI in stage 1.

Use GitHub Actions for the APK build and provide phone-only download/install steps. The requested target is a **new public `FossEdit` repository**, using **only standard GitHub-hosted runners**. Audit the exact files for secrets/personal data, then ask again before uploading or running a remote build. Never upload keys, passwords or the user's videos. Do not claim an APK exists or works without actual build/test evidence.

## Preserved original and later stages

The complete original specification is preserved byte-for-byte at [stages/SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md). No original feature is dropped except for timing/scope explicitly superseded by the approved changes. The stage files retain the remaining requirements, including optional and experimental ones. The original is historical, not permission to override the newer approval.

Stop after stage 1 and wait for the user's RMX3834 test before asking to start stage 2.
