# Stage-1 prospective public upload audit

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
