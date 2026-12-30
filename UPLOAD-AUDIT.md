# FossEdit public upload audit

## Stage 5C — protected recovery copies

- Reviewed the v4 index writer/reader, compatibility fixtures, history and grant retention, private staging, source checks, edit and export selection, low-resolution consent, search, error strings and phone instructions. The five new text files are recovery domain rules, Android transfers, Compose controls, resources and synthetic JVM tests. Test media are synthetic byte arrays in temporary folders; no real project, footage, file checksum or backup is included.
- The same read-only project provider and foreground service handle local recovery work. No new dependency, permission, signer, diagnostics or network access. Gradle, packaging and manual test workflow edits only identify the stage and version. Reviewed the six-file distribution allowlist, separate reports, standard runner and main-only test signing boundary.

## Stage 5B — user-started local tasks

- Reviewed the #9 cancellation repair, its synthetic coroutine regression, failure label and test records. The receipt contains only the interrupted flag. No new dependency, permission, signing or workflow changes. Verified that the regression failed with the previous dispatcher switch.
- Reviewed lifecycle ownership, progress and result notifications, one-time notification permission, background startup, cancel/commit races, timeouts, cleanup, error strings, original vector, JVM and Python tests, manifest checks, package labels and docs. The private service uses only `mediaProcessing` and `dataSync`. Manifest changes allow foreground services and these two types, optional notifications and a bounded CPU wake lock. Source and packaged checks reject other services and unexpected permissions, including network access. Private media remains non-grantable. Notifications contain task status only, with a random cancel action per job. No job contents, identifiers, media or paths in the interruption flag.
- The build workflow, Gradle and packaging changes are stage/version labels. No signer, dependency, runner, environment or artifact inventory changes. Reviewed public source and synthetic checks only; no APKs, backups, generated files, private records or credentials belong in this upload.

## Stage 5A — source details and independent quality controls

- Follow-up to the #7 proxy error: checked the preview and scrub state changes, range and effect tests, numeric-only Media3 error classification in the synthetic suite, strings and docs. No raw exception, media or UI text is uploaded. Build and signing workflows are unchanged.
- Reviewed the output policy, Media3 encoder and MP4 muxer capability filters, original-track and sync checks, preview key derivation, player/export separation, Compose settings and local search, tests and docs. Five new text files: output policy, Android probe, UI, localized labels and synthetic JVM tests. The manual test workflow, Gradle and packaging changes are stage/version labels only. No new dependency, permission, signer or project format. Media3 reference sources and compiler files stayed outside the upload. No local videos, projects or private files are used for these tests.

## Stage 4 — editing proxies

- Reviewed cache and source selection, Media3 generation and validation, playback controls, errors, cleanup, tests, build labels and documentation. The four new files are Kotlin proxy policy/cache, Android encoder coordination, localized strings and synthetic JVM tests. Generated footage, cache keys, real media, private project data and partial files are excluded. The MP4 publisher takes an original timeline; the preview cache is never an export destination. No permissions, dependency or signer changes. Only stage labels change in the manual signed-build workflow and packaging.

## Stage 3 — projects and storage

- Reviewed 99 text files including changes to Kotlin, XML, compatibility/backup tests, docs, build labels, packaging, ignore rules and file checks. The seven new files are the portable backup codec, private copy store/provider, transfer coordinator, storage dialogs, resource strings and synthetic test source. The source and APK preflights check the private/non-grantable provider and reject backup and temporary data extensions. No new permission. In the manual test workflow only the APK and report labels changed; distribution is still six allowlisted files plus separate reports. Test signing remains pinned and main-only.
- The device harness fixes used the SDK's platform-tools, private temporary emulator storage and generated chart, with filtered startup diagnostics. The manual emulator check successfully exercised the existing four APKs without signing or uploading any files. See [PROGRESS.md](PROGRESS.md).

## Android 15 update check

- Reviewed the longer background fixture generated from the existing test chart, document picker, notification progress timing, both source checks and the two Undo steps. The extra footage lives only on the temporary runner. No new workflow, APK or upload.
- Reviewed the matching-snapshot update, notification ID and numeric checks using the Android 15 source and synthetic controls. Only a progress flag is logged; no notification record, intent, UI XML or device files leave the disposable runner. Same test pins and permissions.
- Reviewed the notification-card check for #10: same verified test pair, in-memory UI inspection on the isolated emulator, fixed controls and boolean progress indicators only. No UI dumps, notification contents or Android logs forwarded.
- Rechecked the two local distribution hashes for #8 → #10. Reviewed the new APK pin and selection, phone link and build record. No changes to the workflow, emulator assertions or access.
- Background suite: reviewed the new script, pin selection, labels, manual default and suite choice. Only the disposable Android 15 runner uses the synthetic clip, notification shade, test package permission, private scratch directory emptiness check and Android’s temporary media-processing timeout override, restored in `finally`. No device contents, UI dumps or backups logged or uploaded. No signing environment or additional workflow permissions.
- Checked the emulator-only screen timeout, task-step assertion and allowlisted diagnosis of an empty UI tree. Limit additional output to awake/focused booleans, a node count and fixed labels. No screenshots or raw logs, no workflow or app rebuild.
- The #8 diagnostic pass uses the same APKs, manual standard hosted runner and synthetic project. On failure only, classify emulator process status and extract only numeric exit codes, hardcoded error categories and numeric source locations for known classes. No raw crash text, screen contents, paths, project data or log artifacts. Verified the filter with synthetic unrelated text.
- Quality follow-up: use the verified 5A repair build in the existing stage 4 update path. Check optional HEVC only if offered. Use a synthetic chart with a verified PQ transfer tag for HDR rejection. No camera footage or device logs are required. The test generator, exported files and frame hashes stay on the disposable runner.
- The `quality` check installs the verified stage 4 and 5A test APKs on the disposable Android 15 emulator. Generated 720p video and silence only. Check a shortened MP4 with edit lists ignored, compare decoded frames with the expected original prefix, and check a separate capped export. The comparison uses local frame hashes, never logging frames, hashes, filenames or UI data. No added permissions or uploads.
- `proxies` selects only the pinned stage 3 and 4 signed APKs. Its larger FFmpeg test chart adds alternating bars to check the exported detail. Frame samples are processed in memory on the disposable runner. The shared workflow change adds only the suite choice and default; same manual main-only permissions, no signing or upload.
- The `storage` selection fetches only the verified 2C and stage 3 test APKs. It exercises migration, process restart, backup and restore, cleanup, export, deletion and relinking using synthetic files inside the disposable runner. A manual choice selects a fixed path; no user-provided script or media input, no other runner or permissions. No backup or project data is logged or uploaded.
- Added a separate manual owner-branch-only `android-device.yml` and `tools/device_update.py`. Its only action is the same pinned checkout without persistent credentials. Read-only contents and Actions permissions; the automatic GitHub token is scoped to retrieving previously signed public test artifacts. No signing environment, secret references, release actions, uploads or persistent cache. The standard hosted runner temporarily enables KVM for its user and installs the Android SDK emulator image and distribution FFmpeg. All APKs, generated video, UI dumps and emulator data stay on the ephemeral runner. The log is limited to test milestones and failures, never raw UI dumps, screenshots or data files.
- The source preflight now checks both workflows and rejects unreviewed workflow filenames. Test the downloaded APK hash and sole pinned signer before installing. This workflow is limited to temporary emulator data.

## Stage 2 follow-ups — 2026-12-30

- 2A update `1a7f144` (78 files) and 2B `8ffc7e6` (80 files) passed the source preflight and upload review. Only audience-facing labels/filenames changed in the 2B workflow and packaging; same runner, signer step and distribution/report allowlists. See [PROGRESS.md](PROGRESS.md) for verified run results.
- 2C review: 90 text files, including 10 new Kotlin/XML files. Changes cover offline search, preview settings/measurement, same-format software encoder retry, private cache, synthetic tests, docs and stage labels. Cache files, queries, personal videos, recents, project records, compiled apps and private signing files do not belong in Git. Verified only stage labels changed in the workflow, packaging and build scripts. The distribution label is `FossEdit-2C-test`; no media or cache directories are added to CI uploads.

## Stage 2A — 2026-12-30 · first build approved and completed

The destination is the existing public **`Skyspeedy/FossEdit` → `main`**. The owner separately approved provisioning the private test-only environment, then chose “Push and build” for the reviewed tree. The owner subsequently gave standing approval to continue audited work. GitHub source history, commit metadata, logs, signed test downloads and test reports are public and can be copied.

- **Prospective inventory: 78 text files** (35 Markdown, 21 Kotlin, 7 Python, 6 XML, 3 Gradle Kotlin scripts, one workflow, one properties file, Apache text, public certificate fingerprint, `.gitignore` and GPL license). Compared with the last public stage-1 docs, this includes the stage-1 phone result, signing setup, project/timeline/storage/media changes, compatibility tests and phone instructions. The new manual `android-test.yml` replaces `android-stage1.yml`. `git ls-files` lists the exact inventory after staging; `python tools/check_source.py` fingerprints its names and contents. Recheck the committed tree, intermediate unpublished commits and working tree before upload.
- The review covers hidden files, Git author metadata, new and modified sources, output destinations, the signing path and the workflow. No detected private key, password, token, private email/path, personal video, project data, real media fixture, generated output or binary. Intentional public information includes `Skyspeedy`, its GitHub no-reply author address, RMX3834 / Android 15, user-reported stage-1 core result, test environment/secret **names** and the public certificate SHA-256. Synthetic document references in JVM tests are not private device data. The scanner is heuristic.
- The owner-side private signer is outside Git. The two authorized encrypted environment secrets are restricted to `main`. Never copy either value, the private directory or a backup into source, logs or artifacts. No release key is configured. [Test signing and phone-only backup](TEST-SIGNING.md) and [project upgrade rules](PROJECT-FORMAT.md) describe how to keep future updates compatible.
- Manual **Stage 2A test APK** requires explicit confirmation on the owner’s `main`, `contents: read`, only standard GitHub-hosted `ubuntu-24.04`, pinned actions, no persisted checkout credentials or Gradle cache upload. The workflow checks the test package/version, permissions and legal assets before using the two secrets in the signing step. A signature mismatch stops distribution. The workflow allowlist is `FossEdit-2A-test.apk`, `SHA256SUMS.txt`, `SOURCE.txt`, `LICENSE`, `NOTICE.md`, `APACHE-2.0.txt` plus separate debug unit-test and lint reports. Retention is 14 days.
- The exact audited tree `9e64b61` (78 files, 393,181 bytes) and preceding unpublished commits passed review. [Build #1](https://github.com/Skyspeedy/FossEdit/actions/runs/52791727886) and independent download checks passed. See [PROGRESS.md](PROGRESS.md). Continue auditing changes under the latest approval and track the 2A phone test separately.

## Stage 1 — historical audit

**2026-12-30 · post-audit upload approval received · stage-1 source/build scope only**

Requested target: **new public `Skyspeedy/FossEdit`**. Recheck availability before creation; never overwrite another repository. Only standard GitHub-hosted `ubuntu-24.04` runners are configured. A public repository shares its source/docs, commit metadata and build logs/artifacts with GitHub and anyone who can copy them; removing them later cannot recall copies.

## What is intended for upload

- Stage-1 Kotlin/Compose/Media3 source, Android XML resources and pinned Gradle build configuration.
- Manual GitHub Actions workflow, source/APK/preparation checks and unit tests. The workflow is not triggered by pushes.
- Specification/history/stage documents, README, phone-only instructions, build/privacy notices and GPL/Apache license texts.
- Local commit author: the authorized GitHub identity and **GitHub no-reply email**, not a private email. Git config/credentials/hooks themselves are not part of the source upload.

Intentional public context in the docs/metadata: GitHub username **Skyspeedy**, planned repository URLs, GitHub no-reply author identity, and the test target **RMX3834 / Android 15** with no computer. There is no need to publish a real name, private email, location, phone number, serial/IMEI, video, media filename or device log. The user must approve this public context as part of the upload decision; it is not described as anonymous data.

## Checks and boundaries

- Automated read-only scanning covers the prospective Git file inventory (tracked plus unignored source), not just ordinary visible files. Hidden workflow files are included. Accidentally tracked build/private files are not hidden by directory-skip rules. Symlinks, unexpected binaries/media/signing files, common credential assignments/token/private-key forms and private paths/contact addresses are rejected or flagged for review.
- Source paths, file types, manifest/source write destinations, workflow triggers/permissions/action pins/upload allowlist and public context are reviewed. The source has no embedded credential, personal video, real media fixture, release key or user-supplied password detected. Synthetic test strings are explicitly constructed test data, not actual credentials.
- Original specification hash remains `de105673ef7b81509bfcaadff2631a2715e9b046f05e6a47e856ec66daba1821`; no original video is present or needed. Compiler/linter downloads and JVM output are outside the source folder. Generated/cache/Git state is excluded from source tracking.
- Source manifest has no Internet, microphone, camera or broad media-read permission. The only requested storage permission is legacy write access capped at Android 9. Build #2's strict APK gate caught unnecessary Media3 inherited network-state/wake-lock permissions; they were explicitly removed, not allowlisted. **Build #3 passed the built-APK/transitive-permission verification.**
- CI uploads an **explicit six-file allowlist** only: the debug APK, checksum, exact-source pointer, GPL license, project notices and Apache license. Test/lint reports are a separate allowlisted artifact. No home directory, debug keystore, Gradle cache, signing key/password, video or app-private data is included.
- CI debug signing is disposable and is not a production update/key-backup plan. Test exports are **not** claimed to have verified identifying-metadata removal. Later release gates remain mandatory.
- Heuristic scanning and review cannot guarantee the absence of an undiscovered secret. Any additional file or build fix must be rechecked before an approved push. Do not upload a broader folder/archive or unrelated local files.

## Exact file inventory / evidence

The reviewed source checkpoint is **`eaff7507359fc82ed6131cc937fa2f284f31282c`** (created locally after the audit). It contains **62 text files, 254,135 bytes**. All staged bytes matched the reviewed local files; `git diff --cached --check` passed. Source preflight reported no detected credentials, private contact/path data, media or binaries. The working tree was clean and no remote configured immediately after commit.

This evidence update changes only `PROGRESS.md` and this audit document and is saved as a subsequent local docs-only commit. The final audit includes those new bytes too. `git ls-files` gives the exact 62-file inventory; `python tools/check_source.py` checks it and prints a deterministic file-list/content SHA-256. Before any approved push, rerun it and verify a clean tree/no unreviewed staged or unstaged changes. The final local commit ID is reported to the user only after it exists.

Actual test/build status is in [PROGRESS.md](PROGRESS.md). Passing local source/JVM/workflow checks alone does **not** mean the Android app builds or works. Subsequent CI run #3 did pass all build/package gates and publish a test APK; no phone/media-test success is claimed.

## Permission status

The user explicitly replied **“approve”** after receiving the audit summary and request to create public `Skyspeedy/FossEdit`, upload the reviewed files and run stage-1 CI, including necessary audited stage-1 build fixes and debug-APK/test-report artifacts. The new approval covers the disclosed public GitHub/no-reply identity and RMX3834 / Android 15 context. Source preflight passed again at local checkpoint `577fa5c`; no unrelated change or remote existed before recording this approval.

Use only reviewed source and standard GitHub-hosted runners, recheck any build fixes before pushing, record real results, and wait for the stage-1 phone test before any later-stage implementation. No private media, keys or passwords are authorized for upload. This approval is not a production release/signing or stage-2 approval.

## Approved execution record

- Approval-record commit `016984d` passed source preflight and was pushed to newly created public [Skyspeedy/FossEdit](https://github.com/Skyspeedy/FossEdit). Public visibility, default branch and remote commit were verified. The repository did not already exist; no unrelated project was overwritten.
- The owner-approved manual [Stage 1 APK #1](https://github.com/Skyspeedy/FossEdit/actions/runs/52759403632) was dispatched for that source. Dispatch is not build success. Current build/artifact evidence is maintained in [PROGRESS.md](PROGRESS.md).
- Necessary stage-1 fixes were reviewed and rescanned before each approved push: Android 8 theme compatibility, explicit no-backup exclusions, and removal of unnecessary library-inherited permissions. The additional extraction-rule XML brings the source inventory to **63 text files**; no media/generated/private-signing file was added. Permission checks and lint error gates were retained, not weakened.
- [Stage 1 APK #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293) passed on the standard GitHub-hosted runner, source `288d1531cca2eaebb66d291d60d0d3683dc82079`. The [six-file debug distribution artifact](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293/artifacts/18246110937) and separate test/lint reports were uploaded within the approval. Downloaded distribution inventory, APK checksum and source pointer were checked independently; details/expiry/limits are in [PROGRESS.md](PROGRESS.md).
- This final success-evidence update changes documentation only and must pass source scanning before its push. The actual APK remains the one built from `288d153`; do not claim it was rebuilt for a later docs commit. Stop for the user's phone test.
