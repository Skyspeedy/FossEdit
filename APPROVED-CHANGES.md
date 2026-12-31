# Approved changes — authoritative over original stage timing

The roadmap approval below supersedes the earlier stage-2 grouping and stage-1-only implementation status. Never include credentials, private keys, passwords or user media in Git, build logs or artifacts.

## Release-stage addition — 2026-12-31

Apply the [APK distribution and update requirements](stages/10-early-release.md#release-apks-and-updates) at the first public release and recheck them at [final release](stages/20-final-release.md). This is a future release requirement; current development and test builds continue as planned.

## Roadmap approval — 2026-12-30

- **Whole roadmap:** the owner clarified this applies to the entire FossEdit roadmap, not just stage 2 or the next steps. Continue in order until stopped. Existing feature dependencies, licensing, preservation of originals, signing isolation, privacy and truthful test records still apply.
- **Continuation:** after reviewing the 78-file audit the owner chose “Push and build” through `9e64b61`, then gave standing approval to continue until told to stop and explicitly instructed moving to each next step without approval requests or questions. This supersedes the pauses between stages and parts, including waiting for a phone result. Work in order with distinct commits, builds, test checklists and actual evidence. Record phone checks as pending until reported, never as passed by permission. Keep source audits, standard GitHub-hosted test runners, the test-only signing boundary, and no personal uploads.

- After confirming the core stage-1 phone checks, the user approved **test signing first, then 2A**. The initial authorization covered local implementation, testing, commits and workflow preparation. Later continuation and build permission is recorded above.
- Narrow private provisioning exception: the user explicitly approved generating one test-only signer in private Termux storage, creating a GitHub Actions environment restricted to `main` in `Skyspeedy/FossEdit`, and storing only that keystore and its generated password as encrypted environment secrets. Provide phone-only encrypted backup/restore instructions. Never print private values. No release key, public key material upload as a file, video upload, code push or build dispatch is included in this exception. A public certificate fingerprint may identify the signer.
- **2A:** basic projects, durable read links across reboot, missing-source handling, trim, split, join, reorder, delete and saved undo/redo. Preserve saved projects across updates with versioned storage, compatibility checks and migrations. Keep preview and MP4 output tied to the same cuts.
- **2B:** duplicate, zoom, snapping, rolling cuts. **2C:** shared search/sorting, adjustable preview/performance controls, thumbnail and waveform caching. **Pre-rendering is deferred until measurements show it is needed.**

## User's approved changes

- Stage 1: only import, preview, export to a new MP4, progress, cancel and clear errors. Keep named actions. Move search, sorting and extra performance controls to stage 2.
- Add basic project saving to stage 2 so undo can persist.
- Add recovery copies only after proxies work.
- In stage 14, build only the audio export that captions need.
- Store word timestamps in projects. For plain SRT, label word timing as estimated.
- Finish licensing, privacy and signing basics before the early release.

## Repository, build and identity decisions

- Requested destination: a **new public repository named `FossEdit`**, under the authenticated GitHub account (`Skyspeedy`). Do not overwrite an existing repository. Public source/docs, Actions logs and artifacts can be seen and copied by others.
- Use **only standard GitHub-hosted runners**; no self-hosted or larger paid runner.
- The user authorized the authenticated account's actual GitHub identity and its GitHub **no-reply email** for local commits. Do not invent an author or expose a private email/credential.
- **Mandatory gate:** inspect the exact prospective upload for secrets, personal data, media and generated files, report the result, then ask again. Until that new approval, do not create the public repository, push, upload artifacts or start a remote build. Local preparation/validation remains approved.
- **Gate completed, 2026-12-30:** after the 62-file audit was reported, the user explicitly replied “approve” to new public repository creation, reviewed stage-1 source upload and standard-hosted CI, including necessary audited stage-1 build fixes and debug-APK/test-report artifacts. See [UPLOAD-AUDIT.md](UPLOAD-AUDIT.md). No private media, keys/passwords, production release or stage-2 implementation is approved.

## Resulting allocation

| Area | Approved allocation |
| --- | --- |
| Stage 1 | One-video import/preview/new-MP4 export, typed named actions, honest progress/cancel, clear errors. Ordinary safety/resource cleanup is required; no search/sort UI, benchmarks, Auto mode or extra preview/performance controls. |
| Stage 2 | Three sequential parts with separate builds and phone-test records, as above. |
| Stage 3 | Extend basic saving into autosave/full project management, storage choices, backup/restore and relinking. No recovery-copy feature yet. |
| Stage 4 | Build and phone-test proxies, keeping normal exports linked to originals. |
| Stage 5 | After proxies have passed their stage-4 gate, add recovery-copy choices/protection alongside export controls. Add long-running background export/notifications here; stage 1 may require the editor to stay visible and must clearly cancel interrupted work. |
| Stages 13–15 | Store per-word start/end timestamps and timing provenance in project data. Plain-SRT-derived word timing is visibly **estimated**, not measured speech alignment. Retain correction/review and do not silently treat estimates as precise auto-bleep ranges. |
| Stage 14 | Implement only the caption workflow's M4A export and WAV backup/chunk preparation. This is an approved narrow exception to the last/optional general audio-export formats, not an early general conversion/export menu. Other stage-14 caption-source requirements remain. |
| Before stage 10 publication | Complete licensing/source notices, truthful privacy basics including export metadata behavior, and release signing/update/key-backup basics. Stage 20 is the final audit, not the first compliance work. |

Unknown progress stays indeterminate, and output must be separate from the original. Baseline on-device operation, accessibility, licensing, source safety and honest testing continue to apply. No user video is needed in CI.

## Original reference

[SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md) is the unmodified 224-line baseline, SHA-256 `de105673ef7b81509bfcaadff2631a2715e9b046f05e6a47e856ec66daba1821`. Its old stage-1 search/performance timing and early recovery placement are superseded here, not silently forgotten.
