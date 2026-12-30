# Rules for every stage

Read [SPEC.md](SPEC.md), [APPROVED-CHANGES.md](APPROVED-CHANGES.md), this file, the current stage, and applicable earlier requirements. The approved changes override original timing; the complete historical source is [stages/SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md). Do not build ahead.

**Confirmed setup:** no computer; RMX3834 phone running Android 15. The original setup placeholder below is retained for traceability; the user's confirmed choice is `none`.

Build a public, open-source Android video editor from scratch. I'm a beginner.

- App name: FossEdit (working name; verify availability before first release)
- My computer: [Windows / Mac / Linux / none]

## Goals
- Free; no ads, tracking, watermark or paywalls
- On-device by default; online features optional
- Android 8+, including low-end phones
- GitHub and F-Droid; GPL-3.0-or-later
- Touch-friendly, dark mode, accessible, translatable, right-to-left text

## Tech
Kotlin, Jetpack Compose, Media3 Transformer, whisper.cpp; F-Droid-compatible tools only. Check current official docs.

## Architecture (from the start)
Every editing feature is a named action with typed inputs, used by both buttons and the AI.

## Rules
- Show the plan; the latest [standing approval](APPROVED-CHANGES.md) supersedes the earlier waits for OK and phone tests
- One stage at a time; keep distinct phone-test records and continue in order until told to stop
- Beginner build steps; without a computer, use GitHub Actions
- Test and commit each stage
- Never modify originals; exports match preview
- Handle crashes, low storage, failed exports
- Ask before uploading anything; store API keys securely; never switch providers silently
- Only properly licensed code and assets; disclose F-Droid anti-features
- Never commit passwords or signing keys
- Never upload private material or user videos. The sole explicit exception is the approved private provisioning of two test-only Actions environment secrets described in [APPROVED-CHANGES.md](APPROVED-CHANGES.md). Never put secret values in Git, logs or artifacts. Follow the current standing approval there for reviewed source pushes and test workflows.
- Requested stage-1 destination is a new **public `FossEdit`** GitHub repository; use only **standard GitHub-hosted runners**. Audit the exact files for secrets/personal data and obtain the required **post-audit upload approval** before creating/pushing/running it. Local commits may use the authenticated GitHub identity and its no-reply email as authorized.
- Save this as SPEC.md; keep PROGRESS.md
- Never claim untested things work
- Say when something isn't realistic

## Converting incompatible files
These rules apply whenever conversion is introduced; they do not bring a later conversion feature into an earlier stage. Optional AI adaptation is specified in stage 19.

- Use built-in converters first, without AI (media formats, LUT variants, subtitles, images, audio)
- Never overwrite the original; validate, preview and ask before adding the result
- Ask before sending a file to an online AI
- Don't bypass encryption or copy protection; refuse conversion when the license forbids it; say when something can't be converted

## Carry forward, without building ahead
Typed named actions and honest progress/cancel start in [stage 1](stages/01-import-preview-export.md). In [stage 2](stages/02-timeline-and-undo.md), saving/history and basic cuts start in 2A, extra timeline controls in 2B and search/sorting/performance in 2C. Pre-render only after measurements justify it. Recovery copies follow working proxies in stage 5. Persist word timestamps/provenance in projects; label plain-SRT word timing estimated. Finish licensing/privacy/signing basics before the early release. Preserve earlier storage/history and export privacy protections. Record actual tests, remaining risks and approval/commit status in [PROGRESS.md](PROGRESS.md); never present a later feature as implemented.
