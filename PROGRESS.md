# FossEdit progress

## Current checkpoint

- **Approval:** the owner gave standing approval to continue the **whole roadmap** in order until stopped, without waiting for further questions or approvals. See [APPROVED-CHANGES.md](APPROVED-CHANGES.md). Do not infer phone-test results.
- **Phase:** Stage 6B speed and freeze. Android 15 emulator checks passed through 6A [build #16](https://github.com/Skyspeedy/FossEdit/actions/runs/52877795939/artifacts/18294445268). Skip #12–#15. The only confirmed physical phone result is stage 1 #3 on RMX3834 / Android 15.
- **Setup:** no computer; RMX3834, Android 15. Phone RAM, free storage, codecs and thermal behavior are not measured.
- **Specification:** [SPEC.md](SPEC.md) is the current entry point. The complete original is preserved byte-for-byte at [stages/SPEC-ORIGINAL.md](stages/SPEC-ORIGINAL.md), 224 lines, SHA-256 `de105673ef7b81509bfcaadff2631a2715e9b046f05e6a47e856ec66daba1821`.
- **Upload gate:** keep the [audit](UPLOAD-AUDIT.md) before each push. Only the two approved main-only environment secrets may hold test signing material remotely. Never upload private project data, personal media, keys or passwords to Git, logs or artifacts.
- **Destination:** [public `Skyspeedy/FossEdit`](https://github.com/Skyspeedy/FossEdit), created after confirming the account and target availability. CI uses **only standard GitHub-hosted `ubuntu-24.04`**. No existing repository was overwritten.
- **Git:** `main` uses the approved GitHub identity (`Skyspeedy`) and no-reply email. Stage 1 #3 source: `288d153`. Stage-1 docs: `18030d0`; phone-test record: `bc179d0`; signing setup and revised split: `12d8876`; first 2A APK: `9e64b61`.

## Approved docs-first changes

- [x] Narrow stage 1 to import/preview/new MP4, named actions, progress/cancel and clear errors.
- [x] Move search/sorting and extra performance controls to stage 2.
- [x] Add basic project saving in stage 2 for persistent undo; extend it in stage 3.
- [x] Move all recovery-copy requirements to stage 5, after working stage-4 proxies.
- [x] Limit stage-14 audio-export work to what captions need; general formats remain last/optional.
- [x] Require project-persisted word timestamps/provenance and estimated labels for plain SRT.
- [x] Require licensing/privacy/signing basics before early publication, not first in stage 20.
- [x] Keep original requirements available in a lossless historical snapshot and make precedence explicit.
- [x] Run updated doc checks before creating app code.

## Stage status

| Stage | Scope | Status |
| --- | --- | --- |
| 1 | Import, preview, new MP4; named actions; progress/cancel/errors | **CI passed; user confirmed core phone checks on build #3** |
| 2A | Stable test signer; projects, durable links, basic cuts and saved history | Signed builds #1 and #2 verified; phone update test pending |
| 2B | Duplicate, zoom, snapping, rolling cuts | Signed build #3 verified; phone checks pending |
| 2C | Search, sorting, preview controls, caching | Signed build #4 verified; phone checks/measurements pending. Pre-render deferred. |
| 3 | Autosave/full projects/storage/backup/relink | Signed #5 verified; emulator storage test passed; phone tests pending |
| 4 | Proxies; normal exports from originals | Signed #6 verified; Android 15 emulator passed, phone checks pending |
| 5A | Source details, supported proxy/export controls, sample copy, HDR limits | Signed #8 verified; Android 15 emulator passed except unavailable H.265; phone checks pending |
| 5B | Background export, notifications and interruption handling | Skip #9; signed #10 verified and Android 15 emulator passed; phone checks pending |
| 5C | Protected recovery choices after proxies | Signed #11 verified, Android 15 emulator passed; phone checks pending |
| 6A | Crop, rotation, aspect ratio and backgrounds | Skip #12–#15; signed #16 verified; Android 15 emulator passed including post-export replay; phone checks pending |
| 6B | Basic speed and freeze frame | Skip #17; signed #18 verified. Android 15 timing and phone checks pending |
| 6C | Bounded reverse | Follows 6B |
| 6D | Transitions and cut changes | Follows 6C |
| 7 | Audio/sound effects/manual bleep | Not started |
| 8 | Timed overlays | Not started |
| 9 | Text styles/fonts | Not started |
| 10 | Early release; licensing/privacy/signing basics already complete | Not started |
| 11 | Keyframes/advanced audio/speed curves | Not started |
| 12 | Effects/LUTs/masks/scope | Not started |
| 13 | Editable captions, persisted word timing, templates/review/content | Not started |
| 14 | Caption sources and caption-only audio preparation | Not started |
| 15 | Background removal/optional AI search/auto-bleep | Not started |
| 16 | Finished-video extraction/cut detection/frames | Not started |
| 17 | Experimental burned-in text recovery | Not started |
| 18 | Thumbnail maker | Not started |
| 19 | Optional assistant/AI text-format adaptation | Not started |
| 20 | Final release audit/optional mini game | Not started |
| Last, optional | General extra formats/camera-original check | Not started; optional |

All implementation stages require actual test/build records and a commit when Git author setup is available. Track outstanding phone checks while proceeding. A successful CI build alone is not phone verification.

## Approved stage-1 plan

1. Check official docs and pin compatible Android/Kotlin/Compose/Media3/build versions. Add GPL notices and a simple Android 8+ dark/translatable/accessible/RTL-ready app.
2. Implement typed named actions for one-video import, preview controls and new-MP4 export; never open the source for writing.
3. Keep I/O off the UI thread. Show honest progress/current step, cancel safely, clean temporary/partial outputs where possible and show clear unsupported-media/low-storage/interruption errors. Final publishing is short and noncancellable; a saved receipt prevents late cancellation from falsely claiming nothing was saved. No search/sorting/projects/extra performance settings.
4. Prepare a GitHub Actions debug APK workflow, tests/lint and phone-only source-upload/build/download/extract/install instructions. Ask before uploads/remote runs. No private media or credentials are needed in CI.
5. Record what actually passed/failed, commit when possible, and stop for the RMX3834 test. Stage 1 may require keeping the editor visible; background export/notifications are stage 5.

## Decisions and remaining risks

| Topic | Current decision / boundary |
| --- | --- |
| Undo before full projects | Resolved by approval: basic saving in stage 2, full autosave/project management in stage 3. |
| Recovery before proxies | Resolved: stage 4 proxies must work first; recovery copies and every protection move to stage 5. |
| Stage-1 size/background work | Narrow scope approved. Stage 1 has progress/cancel and safe visible interruption; long background export/notifications arrive in stage 5. |
| Search on system pickers | Search/sort starts in 2C, in app-owned UI. Android/provider UI cannot be controlled by FossEdit. |
| Stage-14 M4A/WAV | Resolved: caption preparation only is approved there; no general audio-export menu. |
| Word timing | Resolved: persist word timestamps/provenance in projects; plain-SRT-derived timing is labeled estimated. Precision still needs correction/review for auto-bleep. |
| Early release compliance | Resolved: licensing/privacy/signing basics are mandatory before stage 10 publication. Stage 20 audits them again. |
| Proxies/Original | Proxies remain opt-in; normal export uses originals. Stage-5 missing-original recovery is labeled, warned and never silent. |
| Basic versus advanced audio/speed | Basic features stay stages 7/6; advanced controls/curves stay after stage 10, allocated to stage 11. |
| Untrusted shaders | Future unresolved feasibility/security risk: validation/limits cannot guarantee no GPU driver crash. Agree on a defensible restricted interface before stage 13. |

Other continuing risks: this is a long-term, large project; one phone cannot establish all Android 8+ compatibility; codec/HDR support is device-dependent; force-stop/reboot may interrupt work; metadata removal needs actual verification; Small transcription/background removal/heavy effects may be slow or hot; OCR/background fill and camera-original matching cannot prove or reconstruct lost information; F-Droid acceptance is conditional. Do not promise these work before testing.

## Permissions and blockers

- Audited uploads and standard-hosted test builds are approved. Recheck files before every push. Phone results must be reported separately.
- Local Git configuration/commit is permitted with the approved GitHub identity and no-reply address. Never expose a saved credential or invent an author.
- Java/Javac, Git, GitHub CLI and AAPT2 are available locally. The standalone compiler/API classes used below are outside Git. The full Android Gradle build and lint require the approved hosted workflow.
- No user video is needed for automated CI. Phone media testing stays on the RMX3834.
- Release keys/passwords stay outside Git/Actions uploads. Only the old disposable stage-1 signature requires a one-time switch. Never uninstall a project-bearing build to resolve a signature conflict. See [test signing and phone backup](TEST-SIGNING.md).

## Evidence log

### Original split checkpoint (before this approval)

- All 224 original lines were read before the initial work.
- The previous split's local checks passed: 201 nonblank original lines were present verbatim, 20 numbered stages existed, relative links resolved and the workspace was documentation-only.
- These historical checks were not app builds/tests. They predate the explicitly approved timing changes and source-to-snapshot move.

### Approved revision / docs-first checkpoint

- Documentation updates: written before any app implementation.
- Local read-only Python assertion checks **passed before app code was created**: original snapshot SHA-256/224-line count unchanged; all relative Markdown links resolve; 20 stages retained; search/performance moved to stage 2; recovery moved out of stage 3 to stage 5; caption-only export and estimated word timing recorded.
- Android build/lint/unit tests/APK install/phone tests: not run; no APK exists yet.
- Uploads/remote workflow runs: none.
- Commit: none yet.

### Stage-1 local implementation / validation — 2026-12-30

- Tool/version decisions and official references: [BUILD-NOTES.md](BUILD-NOTES.md). AGP **8.13.2**, Gradle **8.13**, OpenJDK **17**, Kotlin/Compose compiler **2.3.21**, compile/target SDK **36**, build tools **35.0.0**, Compose BOM **2026.03.00**, Media3 **1.11.2**. At this local-only checkpoint no Android Gradle build had run; subsequent CI evidence is recorded below.
- Local test host: Termux/aarch64, OpenJDK **17.0.21.1**. Kotlin compiler/test-only JARs were downloaded over HTTPS from Maven Central and checked against its published checksums (SHA-1 where stronger sidecars were absent). They and compiled test output stay outside the source repository. No Android SDK/Gradle installation or user video was needed for these JVM checks.
- Implemented source: one-file picker read access; Media3 play/pause/seek; separate temporary H.264/AAC MP4 export and basic output checks; new app-owned Movies/FossEdit destination; per-step progress/cancel; cleanup; safe-code errors; lifecycle interruption; atomic cancel/final-publish boundary. These describe the **source design**, not proven device behavior.
- Added project GPL notices/original vector artwork, exact official GPL/Apache license text, in-app license/source viewer, truthful [privacy notice](PRIVACY.md), no-network-permission manifest, debug-signing boundaries, manual-only standard-runner CI and [phone-only instructions](PHONE-ONLY.md). Production signing, full dependency/privacy audit and metadata removal verification are not finished or claimed.

| Executed check | Actual result |
| --- | --- |
| Kotlin 2.3.21 `K2JVMCompiler` → JVM 17 for action/model/domain and unit-test sources; `JUnitCore` for `Stage1PolicyTest` + `TaskControlTest` | **Passed: 16 tests**. Covers typed action validation, progress, safe generated names, stage-1 input policy, byte copying/cancel/I/O failure, time formatting and concurrent cancel-versus-commit. Does **not** compile/test the Android UI/media implementation. An optional terminal-color native-library warning on Termux did not prevent compilation or tests (exit 0). |
| `python -m unittest discover -s tools -p 'test_*.py' -v` | **Passed: 7 tests**, including synthetic secret/contact/path detection and Git inventory checks. No actual credentials/media used. |
| `actionlint` **1.7.12** on `.github/workflows/android-stage1.yml` (`-shellcheck=`; shellcheck not installed) | **Passed**. Tool downloaded from the official release and matched its published SHA-256. Shell commands have not been executed on an Android build runner. |
| Python AST syntax; independent parsed-YAML assertions | **Passed**: scripts parse; only manual dispatch; `ubuntu-24.04`; read-only contents permission; explicit distribution-file upload allowlist. |
| Artifact-preparation dry run in an isolated temporary folder with a synthetic non-APK payload | **Passed**: six expected files only, matching checksum and exact-source pointer. This is **not** an APK/signature/package-permission test. |
| License text compared with official GNU/Apache URLs | **Passed**: both exact UTF-8 texts match. |
| Four pinned Actions refs compared with official release-tag commits | **Passed**, including dereferencing the annotated Gradle-actions tag. |
| Source preflight (XML/local links/original hash/20 stages/manual runner/no supplied secrets) | **Passed: 62 text source files**, 254,135 bytes at source checkpoint `eaff750`; no detected credential/private-media/private-path payload. Every staged file matched the reviewed bytes; `git diff --cached --check` passed. No remote was configured; the working tree was clean after commit. This docs-only evidence update changes bytes but not the inventory; rerun the preflight before any approved push. Heuristic detection is not a guarantee of no undiscovered secret. |

### First approved GitHub upload/build — 2026-12-30

- Rechecked the audited tree and account before upload: 62 files; no detected credentials/private paths/contact data/media/binaries; exact audited checkpoint `577fa5c`; clean tree; no remote. Requested target returned not found. Approval was then recorded, rescanned and committed as `016984d`.
- Created public [Skyspeedy/FossEdit](https://github.com/Skyspeedy/FossEdit) and pushed only the reviewed source history; confirmed public visibility, `main` default branch and matching remote source SHA. No private media or key/password was uploaded.
- Manually dispatched [Stage 1 APK #1](https://github.com/Skyspeedy/FossEdit/actions/runs/52759403632) for `016984d`, with the workflow's explicit `confirm_upload=true` input. **Failed Android lint** after source compilation, all **16 unit tests passed** (0 failed/ignored, confirmed from downloaded CI report), and `assembleDebug` ran. No APK was published because verification/upload steps were skipped after lint failed.
- Run #1 lint: **1 error, 14 warnings**. Error: base theme used the API-27 `windowLightNavigationBar` attribute despite minimum API 26. Removed the unnecessary setting; retained minSdk 26 and lint errors-as-build-blockers, with no baseline/suppression.
- Also addressed the backup/privacy warning with explicit no-backup/full-backup-disabled manifest configuration and Android 12+ cloud/device-transfer exclusions for all app-data domains. The official [Android backup documentation](https://developer.android.com/identity/data/autobackup) notes OEM device transfer may ignore `allowBackup=false` alone. Added source/APK assertions; physical backup behavior remains untested. Other warning categories are pinned SDK/dependency currency, `getUsableSpace` best-effort behavior and KTX style suggestions; they are not hidden or a reason for an unrelated toolchain upgrade now.
- [Stage 1 APK #2](https://github.com/Skyspeedy/FossEdit/actions/runs/52760657536), source `151d53f`: **unit-test/lint/assemble step passed**, but the strict packaged-permission verifier failed before signature checking/artifact preparation. No APK was published. Inspected official Media3 1.11.2 manifests: common/exoplayer inherit `ACCESS_NETWORK_STATE`, and exoplayer inherits `WAKE_LOCK`. These are unnecessary for stage-1 local foreground playback, so remove them via manifest-merger directives rather than weakening the APK permission allowlist. Media3's pinned network observer handles absent network-state access with a security-exception fallback; no app network/background wake mode is enabled. Real phone playback still needs testing.

### Successful CI / artifact verification — 2026-12-30

- **Passed run:** [Stage 1 APK #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293), completed **2026-12-30 13:43 UTC**, exact source [288d1531cca2eaebb66d291d60d0d3683dc82079](https://github.com/Skyspeedy/FossEdit/tree/288d1531cca2eaebb66d291d60d0d3683dc82079). GitHub API confirms manual dispatch, success and only the standard `ubuntu-24.04` label in the GitHub Actions runner group.
- **Download:** [FossEdit-stage1-debug-3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293/artifacts/18246110937) (ZIP; signed-in GitHub browser required). Extract it, then install `FossEdit-stage1-debug.apk`. Artifact expires **2027-01-13 13:43 UTC**. [Phone-only steps](PHONE-ONLY.md); do not download the test-report artifact for installation.
- **Reports:** [stage1-test-reports-3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293/artifacts/18244419990). Downloaded HTML reports confirm **16 tests, 0 failures, 0 ignored**. Android lint passed with **0 errors and 13 warnings**: SDK/dependency currency, best-effort usable-space checks and KTX style suggestions. Gradle setup also warns that pinned 8.13 is out of date; this is disclosed, not suppressed or a claim of a production toolchain/security audit.

| CI gate / independent artifact check | Actual result |
| --- | --- |
| Source preflight and checker tests | **Passed:** 63 reviewed text source files; 7 checker tests; no detected credential/media/private-path payload. |
| `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` | **Passed** on the approved hosted runner. |
| Packaged permission/minimum-API/license/private-payload checks | **Passed**. Legacy write permission capped at API 28 and AndroidX's app-signature-protected receiver permission are the only allowed entries; no Internet/network-state/wake-lock/camera/microphone/broad media-read access. Explicit no-backup configuration and extraction-rule resource present. |
| APK signature verification | **Passed:** `apksigner verify --verbose`; v2 signature verified, one signer. Debug-signed test build, not a production signing/update plan. |
| Artifact upload | **Passed:** only the six allowlisted distribution files, plus separate test/lint reports. No private signing key/password/video. |
| Downloaded artifact recheck | **Passed:** exact six-file inventory, matching SHA-256, exact-source pointer, APK ZIP integrity, expected license/rule resources and no detected media/private-key payload. License texts match the reviewed source. Downloaded output stays outside source tracking. |

APK size: **14,895,797 bytes**; ZIP download size reported by GitHub: **14,206,554 bytes**. APK SHA-256 (not the ZIP digest):

```text
217a5292c556e5ef5d3367e4d1fce26930c1d9cbef760342e1bcf53b13d9ceea
```

### Stage 1 phone test — 2026-12-30

- **User-reported pass:** build #3 on RMX3834 / Android 15 installed, imported and previewed a clip, exported a separate playable MP4 with correct picture and sound, left the original unchanged, and passed the Cancel check.
- **Not separately confirmed:** individual playback controls, orientation and timing comparisons, picker cancellation, unsupported inputs, low space, cleanup after provider failure, backgrounding/reopening, accessibility/RTL and physical backup-transfer behavior. No release build or emulator test is claimed.
- This is an experimental debug test APK, not a production/F-Droid release. Identifying-metadata removal is not verified, and encoder/provider behavior is phone-dependent. Keep the editor visible during export; only the short final publish step is noncancellable.
- The user subsequently approved the [revised 2A plan](stages/02-timeline-and-undo.md) and private test signer setup. The stage-1 upload authorization does not cover new stages.

### Stable test signing — 2026-12-30

- Established a private owner-side test identity outside Git. Verified local permissions and [public certificate fingerprint](tools/test-certificate.sha256). Provisioned only the approved two encrypted environment secrets, verified their names and the GitHub `fossedit-test` branch policy (only `main`). No push or Actions run for this step.
- Prepared the manual `android-test.yml` workflow with per-step secret scope and no disposable signing fallback. Signing runs after Gradle; publication requires exactly the pinned signer. Kept the existing test package ID and added a rising test build number. The release key remains separate and unset.
- Local workflow lint, synthetic backup encryption/decryption and certificate-checker tests passed. See [phone backup and restore instructions](TEST-SIGNING.md). The owner must choose the private passphrase and make an off-phone backup. No real backup, CI signing, APK update or 2A phone result is claimed here.

### 2A — local implementation and checks, 2026-12-30

- Basic new/save/open, private versioned project index, immutable clip records, transactional delta history and saved Undo/Redo. History can be inspected, bounded and cleared. The [compatibility contract](PROJECT-FORMAT.md) covers migration, retaining grants through undo/redo and refusing to overwrite unsupported formats.
- System document picker with verified persistent read grants. Check all active originals on open, restoration of undo/redo cuts and before export. Missing or mismatched links keep the project editable and block incomplete output. Retry or reauthorize the same document, without guessing replacement files by name.
- Bracket trim handles with time readout and source frame seeking, split, join, long-press reorder and accessible move buttons, delete. Typed actions drive edits. Preview and export share the flattened cuts; other aspect ratios fit inside the first canvas. Keep the foreground export pipeline and original-file protections from stage 1. This describes code, not a device result.

| Executed locally | Result |
| --- | --- |
| Kotlin 2.3.21 / JDK 17 JVM tests | **34 passed**: 16 earlier tests and 18 timeline/storage tests. Includes exact cut/seek boundaries, changes without filling gaps, lost or changed links, branch/limit behavior, reopening after each edit, shared grant retention, stale writer rejection, simulated failed saves before/after index replacement, damaged data, frozen v1 migration, 2A compatibility and unsupported formats. No real media or Android runtime. |
| Android source check | **Passed**: AAPT2 compiled and linked app resources against the API 36 reference JAR with a temporary unmerged manifest package. Kotlin and Compose compiler 2.3.21 compiled all app Kotlin against Android/AndroidX/Media3 libraries; all 109 string references resolved. The standalone classpath initially lacked NavigationEvent, and a non-public directory-open flag was replaced with the public Android API before this pass. The optional native terminal-color library still warns on Termux; compilation exited 0. This is not a Gradle APK build or lint run. |
| Signing and backup | **Passed locally**: SDK 35.0.0 `apksigner` rejected the prior identity against the new pin, then signed and verified an isolated temporary copy of stage 1 #3 twice with the stable test identity. No copy distributed. Synthetic GPG backup, verification, overwrite refusal and restore passed without using the real key for that backup test. Owner-controlled encrypted backup is still pending. |
| Workflow and distribution | **Passed**: 8 Python checks, `actionlint` 1.7.12 (`-shellcheck=`), parsed YAML and exact signing-step/artifact allowlists, synthetic packaging/inventory/checksum/source-link trial. Only the manual workflow for `main` uses the two approved test secrets, after package validation. |

**Phone checks pending:** real install/update, provider grants across reboot, missing and returning storage, process death, actual preview/trim gestures, multi-clip export order/duration/rotation/A/V sync, cancellation, low space, accessibility/RTL and device performance. Test these with [PHONE-ONLY.md](PHONE-ONLY.md). An in-place update needs two signed builds. Do not claim future upgrades are guaranteed. No 2B, 2C or pre-render work is included in the 2A builds.

### 2A build #1 — 2026-12-30

- The owner approved the audited upload. Verified the pushed commit [9e64b61](https://github.com/Skyspeedy/FossEdit/tree/9e64b617c9eb2544425c6e0e584b8b72afc14d44) on `main`. [Manual CI run #1](https://github.com/Skyspeedy/FossEdit/actions/runs/52791727886) passed on a standard GitHub `ubuntu-24.04` runner. [Download 2A #1](https://github.com/Skyspeedy/FossEdit/actions/runs/52791727886/artifacts/18257348488) — expires 2027-01-13 16:31 UTC. This is the baseline for the in-place update test.
- [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52791727886/artifacts/18257253612): 34 JVM tests passed, none failed or ignored. Eight Python tests passed. Android lint: 0 errors, 17 warnings (6 SDK/dependency, 1 possible plural, 4 storage estimates, 6 KTX suggestions). Gradle setup noted the pinned 8.13 version is out of date.
- Downloaded distribution: exactly six allowlisted files. Checked APK integrity, exact source, license assets, backup rules and checksum. `org.fossedit.app.debug`, version code **20001**, API 26 minimum, 36 target; AndroidX private receiver and legacy write capped at 28. AAPT2 also reports the implicit legacy read grant associated with writing through API 28. No such storage permission on Android 15.
- Downloaded APK signature independently verified with `apksigner`: exactly one matching pinned signer, v2 and v3. Both signing secret value lines were masked. APK **15,071,594 bytes**, SHA-256 `11e64199a7b539df18b8ef9201eebe3d0c70ba6e6968278a2b462ffc3114ee59`. Hosted signing is confirmed; the owner's off-phone backup is unconfirmed.

### 2A update preparation

- Show the installed version code in the editor, clarify the history summary, compare the whole previous project index before saving and only clean known record names. This protects against a stale edit with a coincidentally equal revision number and avoids deleting unknown extensions. The 2A project layout stays at index v2 and record v1.
- Local resource link and Android/Kotlin/Compose source compile passed. **36 JVM tests passed**, including equal-revision divergent history and preserving unknown extension records during cleanup.

### 2A build #2 — 2026-12-30

- [Manual run #2](https://github.com/Skyspeedy/FossEdit/actions/runs/52797989613), source `1a7f14448638814062c4993c03fd938352306bdc`, [download 2A #2](https://github.com/Skyspeedy/FossEdit/actions/runs/52797989613/artifacts/18259279851) (expires 2027-01-13 17:06 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52797989613/artifacts/18260558637): **36 tests passed**, 0 failures/ignored, Android lint 0 errors and 16 warnings (plural warning resolved).
- Verified six distribution files, source pointer, license assets, ZIP integrity, matching checksum and the same single pinned v2/v3 signer, package `org.fossedit.app.debug`, higher version **20002**. APK size **15,071,594 bytes**, SHA-256 `43940a2aa27d3304b4d735f9f44d464523d2b6e12a355ff39eec55573f8ddc7b`. Actual update with an existing project is a separate phone test.

### 2B timeline

- Duplicate a linked clip with a new ID, expand the time scale and expose snapping with an off switch. Add independent junction gestures and an accessible cut slider. A roll moves only the two adjoining source boundaries, preserves duration and records one reversible change. Keep transition creation in stage 6. Use the same test update workflow, package and signer.
- Implemented the above. Local standalone API 36 Kotlin/Compose compile, resource linkage and workflow lint passed. **40 JVM tests passed** including source-limited rolling cuts, locked junctions, joined clips, duplicated references, history on reopen, zoom edge cases and disabling snap. Still untested on a phone: gesture handling, preview frames, accessibility, real exports and update behavior.

### 2B build #3 — 2026-12-30

- [Manual run #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52801387248), source `8ffc7e6c4b52dba5bd5356106cc9ad6f5334f56f`, [download 2B #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52801387248/artifacts/18263015062) (expires 2027-01-13 17:25 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52801387248/artifacts/18262681531): **40 tests passed**, none failed or ignored; Android lint 0 errors and 16 warnings.
- Verified the six distribution files, source pointer, license assets, integrity, checksum and the same pinned sole v2/v3 signer on `org.fossedit.app.debug`, version **20003**. APK **15,108,458 bytes**, SHA-256 `f3bd79b38a16152f6d5026cc78da4aed507c5f70a3aec2a8521725bf4d83fc70`.

### 2C — shared search and preview performance

- Implement offline scoped/app-wide search with per-action aliases and localized labels, typo tolerance, recent or alphabetical ordering, and clearing recents separately from edit history. Search opens tools or reveals their controls without triggering a destructive edit. Lists are searchable views; the actual timeline and undo journal always retain edit order.
- Preview-only resolution and frame rate, device-based Auto and manual choices. Measure first-frame time, managed heap, dropped decoder buffers and playback time. Try an effects-free player if effects fail. Original sources still decode at native quality. Auto thresholds are initial heuristics, not a measured improvement. Export uses its own original-source plan.
- Idle thumbnail and waveform cache for the current up-to-four-second slice, bounded by cut points. Scope decoding to the current playhead and pause while playing, exporting or hidden. Evict only cache-owned files with a free-space reserve. No optional pre-rendering. No proxy or caption jobs exist yet; pause those during playback when introduced.
- Local **47 JVM tests** and **8 Python tests** passed. Additional JVM coverage: local/whole-app matching, typo and accent handling, usage clearing, manual override/Auto signals and before/after readings, slice and PCM boundaries, stale and damaged tiles, low storage and preservation of project data on cache cleanup. Workflow lint passed. Phone measurements and actual media behavior remain pending; use [PHONE-ONLY.md](PHONE-ONLY.md).
- Preview settings stay out of Transformer. A failed hardware video encoder setup may make a single same-format software attempt when the platform provides one; the user can still cancel and any format fallback remains an error. No conclusion about speed, encoder support or thermal behavior on RMX3834 yet.
- Standalone API 36 AAPT2 link, Kotlin/Compose compilation and 185 Kotlin string references passed, including the encoder retry. The optional Termux terminal-color library warning was nonfatal. The hosted Gradle build and Android lint are the next checks.

### 2C build #4 — 2026-12-30

- [Manual run #4](https://github.com/Skyspeedy/FossEdit/actions/runs/52806027797), source `5167054fb5f4159cf60674bff205c2f1023c02da`, [download 2C #4](https://github.com/Skyspeedy/FossEdit/actions/runs/52806027797/artifacts/18262633780) (expires 2027-01-13 17:51 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52806027797/artifacts/18264830096): **47 tests passed**, none failed or ignored. Android lint 0 errors and 22 warnings (6 SDK/dependency, 7 storage estimates, 9 KTX suggestions).
- Verified the six distribution files, source pointer, license assets, integrity, checksum and same pinned sole v2/v3 signer on `org.fossedit.app.debug`, version **20004**. APK **15,235,434 bytes**, SHA-256 `ab6f8f77e5d02cdea251cedde8f0081920c9e70a2604647e480a5c55a2b1a400`.
- Prepared a separate [manual update check](.github/workflows/android-device.yml) to install the exact four signed APKs in order and exercise a synthetic project. The Android emulator and RMX3834 results are separate. See [build notes](BUILD-NOTES.md).
- [Emulator attempt #1](https://github.com/Skyspeedy/FossEdit/actions/runs/52808259664) verified all four downloads but could not start the test because `adb` was absent from the runner command path. Explicitly install and use the Android SDK platform-tools directory. No app behavior was tested in that attempt.
- [Attempt #2](https://github.com/Skyspeedy/FossEdit/actions/runs/52810011284) reached ADB but timed out before an emulator connected. Use an explicit temporary AVD directory, reduce the data partition, disable Vulkan and report filtered pre-install startup errors if needed. No APK was installed in this attempt.
- [Attempt #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52811972844) booted Android 15, then failed copying the generated chart directly to Downloads. Install #1 first, ensure shared storage and Downloads are available, then copy from the emulator’s temporary folder. Capture only allowlisted diagnostic categories on failure.
- **[Android 15 emulator attempt #4 passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52813847251)**, harness `15ba12384ba849c40ae700e3ad5aa4591928ec96`, standard hosted `ubuntu-24.04`. Verified all four fixed APK hashes and signers. Installed 20001, imported a generated 8-second test chart with silence in Files, undid import, updated to 20002, reopened and redid it. Rebooted and reopened the linked timeline without reselecting the video. Installed 20003, duplicated and undid; installed 20004 and redid. Checked audio peaks and typo search for Split. The separate MP4 had decodable video and audio and was within 0.25 s of 16 s. The input SHA-256 still matched. This covers the synthetic emulator case only; the physical RMX3834, A/V sync, gestures, accessibility and performance still need separate checks.

### Stage 3 — projects, storage and backups

- Extend the transactional autosave path with last-project/paused-position resume, rename, duplicate, close and confirmed delete. Keep old projects linked until the user chooses otherwise. Index v3 adds a per-project preference; preserve the two previous schema readers, clip and delta formats, and the current Undo/Redo cursor.
- Keep optional full copies outside cache and automatic Android backup, accessed through a private, read-only provider. Stage and check media before publishing the index. Clean up interrupted transfers conservatively on startup. **Free up space** checks the displayed cache size again before removing recognized preview files only.
- Stream a portable `.fossedit` backup to a new local document. History and footage are separate opt-ins; both default off. Restore to a new project, validate both history branches, reject damaged data and require relinking when media is omitted. Relinking uses explicit selection and metadata checks, not proof of byte identity. Details: [project compatibility](PROJECT-FORMAT.md) and [phone tests](PHONE-ONLY.md).
- Local validation: **59 JVM tests** passed, including versioned fixtures, missing-media relinking across undo/redo, default and full backups, truncated/damaged/unknown archives, cancellation, simulated low space, interrupted transfer cleanup with a saved redo branch and unreadable projects, stale delete and cache-size confirmations. **8 Python checks**, workflow lint, API 36 resource link, Kotlin/Compose compilation and 230 string references passed. The optional Termux terminal-color library warning was nonfatal.
- Still to verify on RMX3834: file picker/provider behavior, in-place migration, interrupted operations, private-copy playback, backup and restore with real files, relinking and cache cleanup. No recovery-copy feature in stage 3.

### Stage 3 build #5 — 2026-12-30

- [Manual run #5](https://github.com/Skyspeedy/FossEdit/actions/runs/52816793222) on a standard GitHub-hosted `ubuntu-24.04` runner, source `d064a3894eccbb047d06a8bd87ad6884873e7106`. [Download stage 3 #5](https://github.com/Skyspeedy/FossEdit/actions/runs/52816793222/artifacts/18267149801) (expires 2027-01-13 18:52 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52816793222/artifacts/18268317249): **59 tests passed**, none failed or ignored. Lint: 0 errors, 26 warnings and 2 hints.
- Verified the six-file distribution, exact source pointer, licenses, ZIP integrity, checksum, package `org.fossedit.app.debug`, version **20005** and the same sole pinned v2/v3 signer. APK **15,337,834 bytes**, SHA-256 `f0b3a395828e6c90763d3088467364a50fbc60df8de6469dd7851ca4eae153ec`. The manual emulator workflow now has a separate `storage` path using just #4 and #5.
- **[Android 15 storage test passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52818029685)**, harness `b09e757593fb67e49e299a682ec87fcb1830592d`. The emulator updated from #4 to #5 with a generated clip, migrated the project, force-stopped and resumed with Redo. Wrote a full backup through the document picker. Moved the original, restored a separate copy, cleared preview cache, redid the duplicate and exported a decodable 640 × 360 MP4 (16 s ±0.25 s, audio and video). Deleted the restored project, explicitly relinked the older project, redid the duplicate and verified the source bytes. The original document identifier might survive the same-volume rename. No backups or media were uploaded. Downloaded APK inspection also confirmed `exported=false` and `grantUriPermissions=false` for the private provider.

### Stage 4 — low-resolution editing proxies

- Add an explicit playback choice in Preview, defaulting to Original. Build only from verified full sources in the live timeline. Use one complete preview copy per eligible source so trim, roll, split and duplicate share the same timestamps. Keep original references in the project, history, backups and normal export plan.
- Use a bounded private, size-first cache. Check the input content on generation/reuse and the output bytes on reuse, validate dimensions, duration, codec and track presence. Offer pause or cancellation with incomplete-file cleanup; keep completed entries during a pause and restart the interrupted video on resume. Missing originals still need relinking.
- Compare playback and export with larger generated footage on Android 15, track the separate RMX3834 measurements and phone checklist. Recovery copies require working proxies and belong to stage 5.
- Implemented the above playback and cache paths. Local **65 JVM tests passed**, including orientation and sizing, small files, mixed cuts and duplicates, unchanged saved full-quality references, relinking and source changes, corrupt cache hits, cancellation, process interruption, storage pressure, active-file protection and size-first cleanup. **8 Python checks**, API 36 resource linking, Kotlin/Compose compilation, 257 string references and workflow lint passed. The upload review covered 103 text files. Performance on the phone remains unmeasured.

### Stage 4 build #6 — 2026-12-30

- [Manual run #6](https://github.com/Skyspeedy/FossEdit/actions/runs/52821956874) passed on the standard hosted runner, source `16e0dbf0c7014bd6b11fcba208576e873ac59ba3`. [Download stage 4 #6](https://github.com/Skyspeedy/FossEdit/actions/runs/52821956874/artifacts/18268694523) (expires 2027-01-13 19:22 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52821956874/artifacts/18268434855): **65 tests passed**, none failed or ignored. Lint: 0 errors, 33 warnings and 2 hints.
- Verified the six-file distribution, source, licenses, integrity, checksum, package `org.fossedit.app.debug`, version **20006** and single pinned v2/v3 signer. APK **15,382,890 bytes**, SHA-256 `0434586720675eaaee9ffb1fe4ace7b9e28bf4f7f6ed7a03731800b892af4b5d`.
- Prepared the `proxies` Android 15 path for #5 → #6. A one-pixel bar chart tests original detail as well as frame dimensions. Local FFmpeg control: source and direct H.264 encode both gave contrast 255; a 720p → 360p → 720p scale gave 0. This control does not test the app.
- **[Android 15 proxy test passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52823680418)**, harness `de887c9760721ddeead54728461330a7a8e59df4`. Installed #5 then updated to #6 with a 1280 × 720 generated clip. Generated and played the 640 × 360 proxy, redid the duplicate, switched to Original and back to proxies. Exported a separate decodable 1280 × 720 MP4 with audio and video, 16 s ±0.25 s. The one-pixel contrast test passed at 2 and 10 seconds. Moved the original outside the document provider, saw the missing-source and relink controls despite a cached proxy, cleared the cache, relinked, undid the duplicate and checked the original bytes. This is a synthetic Android 15 emulator result, not an RMX3834 performance or reliability result.

### Stage 5 plan

1. Read file details on demand from original tracks. Add separate quality controls for MP4 export and proxies, with Original defaults, estimates and supported combinations. Keep AAC plus H.264 or H.265, check output and distinguish compressed sample copy from encoding. Keep edit-list trimming off. Handle HDR explicitly and reject unverified color conversion.
2. Add user-initiated local background tasks with progress, cancellation, notifications, platform timeouts and cleanup. Check interruptions and Android 8–15 permission behavior.
3. After working proxies, implement separately protected, verified recovery choices, relinking first, explicit low-resolution export warnings and separate removal rules. Keep actual phone tests and recovery dependency evidence distinct.

### Stage 5A — original details and quality controls

- Added on-demand original file details, per-format encoder and MP4 support checks, independent proxy and export defaults, marked sliders with reset, size estimates and shared search. Keep output settings in the open session, revalidate for the current timeline, vary preview keys by settings, and never write these choices to edit history. H.264 by default, H.265 where supported, AAC for audio. Detected HDR has a specific unsupported message; no silent tone mapping. Original is not a promise of identical quality after encoding.
- Permit video copy on a matching single cut with a sync sample exactly at its start. Force encoding for the other cases, including frame-cap-only changes. Keep edit-list trimming off. Check target format, dimensions, capped frame count, audio and timing before publishing. Report Media3’s actual video conversion result when known.
- Initial checks: **71 local JVM tests passed**, including encoder intersection, rotated dimensions, unsupported settings, exact vs nearby sync starts, full-source vs cut duration estimates, frame caps, independent cache keys and mixed-source previews. Passed 8 Python checks, signed-workflow lint, 301 string references, API 36 resource linking and Kotlin/Compose compilation. A separate Android 15 test and RMX3834 checklist cover playback, export, trimming and the original references. No phone results yet.

### Stage 5A build #7 — 2026-12-30

- [Manual run #7](https://github.com/Skyspeedy/FossEdit/actions/runs/52829391638) passed on a standard hosted runner, source `daa810d71f0897b2e582b0ed0b8eb420154c09bd`. [Download 5A #7](https://github.com/Skyspeedy/FossEdit/actions/runs/52829391638/artifacts/18273144557) (expires 2027-01-13 20:07 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52829391638/artifacts/18273867257): **71 tests passed**, none failed or ignored. Lint: 0 errors, 33 warnings and 2 hints.
- Independently checked the six-file distribution, source, licenses, integrity, checksum, package `org.fossedit.app.debug`, version **20007** and single pinned v2/v3 signer. APK **15,468,906 bytes**, SHA-256 `7b0de2e22106e1810e0afea5d9e5013b275db38d3ef5103d9919d14f8f50cc7d`.
- The new `quality` emulator path uses #6 → #7. Local FFmpeg controls with MP4 edit lists ignored: a 4.012 s tail trim kept the first 97 video frames exactly; scaling and capping an 8 s copy at 15 fps produced 120 different frames. These controls test the verifier only.
- [Android 15 test #6 → #7](https://github.com/Skyspeedy/FossEdit/actions/runs/52831298111), harness `b3148f7949f406c63ddec4ba1ed48c398fb980e2`: restored Redo, read the original 720p24 details and estimate, generated the 640 × 360, 15 fps, 1,000 kb/s target preview, and kept Original for export. **Failed** when operating the end handle: the app reported a lost preview. The run did not reach the export assertions. That message covers multiple player errors; the exact cause was not established.
- Follow-up: reuse the current clipped decoder for in-range handle positions, stop before opening full footage for an extension, skip redundant render effects on limited proxies, ignore superseded player errors and retry direct playback before dropping proxies. The check now requires the proxy to remain active after the trim and can report a numeric player error code.

### Stage 5A build #8 — 2026-12-30

- [Manual run #8](https://github.com/Skyspeedy/FossEdit/actions/runs/52834155366) on the standard GitHub runner, source `ebb511948f71234c0272496992ab705d0fd057ab`. [Download 5A #8](https://github.com/Skyspeedy/FossEdit/actions/runs/52834155366/artifacts/18275009248) (expires 2027-01-13 20:35 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52834155366/artifacts/18274304176): **73 tests passed**, none failed or ignored. Lint: 0 errors, 33 warnings and 2 hints. Local tests passed too, including new cases for mixed playback targets and trim source boundaries. API 36 compile, resource linking and 302 string references passed.
- Verified the six-file distribution, source, licenses, integrity, checksum, package `org.fossedit.app.debug`, version **20008** and single pinned v2/v3 signer. APK **15,468,906 bytes**, SHA-256 `26280a614f47f3b9b62e61124ff985c327f9521bbbddf0da451d0ba8e1046172`. Prepared the #6 → #8 emulator check with optional H.265 and synthetic PQ-tag rejection. Verified the synthetic control locally with FFprobe and decoded its 24 frames; this tests signalling only.
- [First #6 → #8 Android 15 run](https://github.com/Skyspeedy/FossEdit/actions/runs/52835753978), harness `7094f5a8a2e23ba36bb2a9b65afa979f96b45d89`: history and details passed. **Timed out** after tapping Make proxies, with no known controls visible. The run did not reach trim or export; no crash cause was available. Added failure-only process state, allowlisted error categories and numeric exit/source locations to distinguish app failures from emulator or UI issues without emitting raw diagnostics.
- [Diagnostic run](https://github.com/Skyspeedy/FossEdit/actions/runs/52837443923), harness `de43ed8fdab559ca501e3d801eb24e905d0cf059`: verified the three custom settings and estimate. **Timed out** waiting for the proxy label. FossEdit was still running, with only Android exit reason 16 (package update) and no matched crash. Test the active display separately: extend the disposable emulator’s screen timeout, observe the intermediate processing step and distinguish an empty UI tree from a missing label. The cause is still unconfirmed.
- **[Android 15 quality test passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52838947939)** with a longer emulator screen timeout, harness `622ff46b7bcd61e5c5ad3f0a43d8062fb2a65506`, #6 → #8. Restored Redo and read the original 720p24 details. The 360p, 15 fps, 1,000 kb/s target preview stayed active through the end trim. Original export copied the visible prefix pixel-for-pixel with no hidden tail when decoded ignoring edit lists, plus decodable AAC. Undo, separate 360p 15 fps encode and independent reset passed. **H.265 skipped**: unavailable at 360p on this emulator. The synthetic PQ-tagged file was rejected; timeline and original bytes were preserved. The earlier timeouts remain unexplained. RMX3834 checks are separate.

### Stage 5B — background tasks

- Added a private foreground service for user-started local exports, proxies, backups, restores and private copies. Share a single session with the window, pause playback when hidden, retain the active job and reject stale cancellation intents. Only start the work after foreground acknowledgement. Keep final publication non-cancellable. Deliver task-only notifications with progress, cancellation and outcomes when allowed. If disabled, keep progress and cancel in the app.
- Android 15 media processing and local file transfer service types, bounded partial wake lock, five-hour app limit and Android timeout handling. Stop promptly on timeout and report the actual outcome after cleanup. A private unfinished-work flag warns on next launch; no automatic job replay. Project and backup formats are unchanged.
- Passed **76 local JVM tests**, including task selection, missing sources, cancellation, pause, timeout and published-with-warning outcomes. Existing racing cancel/commit tests passed. **9 Python checks**, signed-workflow lint, API 36 resource linking, 317 string references and Kotlin/Compose compilation passed. Reviewed all 115 text files and changes to service and permission checks. Separate [phone checklist](PHONE-ONLY.md) prepared. Device startup, background completion, cancellation and timeouts still need runtime checks.

### Stage 5B build #9 — 2026-12-30

- [Manual run #9](https://github.com/Skyspeedy/FossEdit/actions/runs/52840531171) passed on the standard hosted runner, source `9eae18b797e60d1cbab964974c4cda4eb94ec9e3`. [Download 5B #9](https://github.com/Skyspeedy/FossEdit/actions/runs/52840531171/artifacts/18278721610) (expires 2027-01-13 21:13 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52840531171/artifacts/18278631868): **76 tests passed**, none failed or ignored. Lint: 0 errors, 38 warnings and 2 hints. The interruption flag uses synchronous preference writes on the I/O dispatcher.
- Verified distribution inventory, licenses, source, integrity, checksum, package `org.fossedit.app.debug`, version **20009**, single pinned v2/v3 signer, permissions and private service flags. APK **15,493,552 bytes**, SHA-256 `099727aa060c0be10923ef02c21e5442d7d5afe4d86df0bb10b0d0b8c70681db`.
- Prepared the #8 → #9 `background` suite. Local synthetic controls verified foreground type recognition, cleanup failure detection and restoration of a temporary timeout on test failure. A doubled FFmpeg control had 384 frames and retained the one-pixel detail at 2 and 10 seconds. App results require the emulator run.
- [Android 15 #8 → #9](https://github.com/Skyspeedy/FossEdit/actions/runs/52841921326), harness `89baf435eb35942305735ba59e689f9a384e33fa`: denying notifications still allowed an export, Home and a running media-processing foreground service. **Failed** after the in-app Cancel tap: the progress panel stayed on Stopping safely. No cleanup, notification-cancel, force-stop, timeout or completion pass claimed.
- Reproduced in a JVM test using the pinned coroutines 1.10.2: the cleanup write ran but the cancelled coroutine never reached the service-release callback. A combined non-cancellable context and dispatcher switch still checks cancellation when returning to the editor. Nest the I/O switch inside the non-cancellable scope, and warn if clearing the status fails.

### Stage 5B build #10 — 2026-12-30

- [Manual run #10](https://github.com/Skyspeedy/FossEdit/actions/runs/52844829166) passed on the standard hosted runner, source `ed334418f5d9e82275afb0e3030ffc936897e4f4`. [Download 5B #10](https://github.com/Skyspeedy/FossEdit/actions/runs/52844829166/artifacts/18278304390) (expires 2027-01-13 21:40 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52844829166/artifacts/18278419283): **77 tests passed**, none failed or ignored. Lint: 0 errors, 38 warnings and 2 hints. Local API 36 compile, resource linking, 318 string references and all 77 tests passed, including return from cancelled cleanup for both successful and failed writes.
- Verified distribution, checksum, licenses, source, package `org.fossedit.app.debug`, version **20010**, pinned v2/v3 signer and foreground types. APK **15,493,552 bytes**, SHA-256 `1563cddf747ec2164df9d19fc30c58491a08e0d8d4c24dfdfd491bdf73596e66`. The background test now checks #8 → #10 against the same assertions as #9.
- [Android 15 #8 → #10](https://github.com/Skyspeedy/FossEdit/actions/runs/52846054799), harness `03d59e9d64e188fd1ca7df2e98c6a8cf43452080`: **passed** denied notifications, media-processing service after Home, cancellation inside FossEdit, service shutdown and cleanup. The stuck panel from #9 cleared. With notifications enabled the test saw the export title but **timed out** waiting for the exact step text in the shade. Android 15’s [standard template](https://android.googlesource.com/platform/frameworks/base/+/android-15.0.0_r1/core/java/android/app/Notification.java#5828) can hide that text while showing a progress bar. Check the in-app step before Home, then check progress and the action on the export card itself. Notification cancellation and later steps are still unconfirmed.
- [Progress-card run](https://github.com/Skyspeedy/FossEdit/actions/runs/52848039734), harness `8256ef50a9705db53e7de8fc83b379fa4a96e6b8`: in-app cancellation passed again. The first UI snapshot found the notification title. The next snapshot had zero matches, including for the title, so the test failed before tapping Cancel. Android UI Automator requires a second of idle time per dump; the cause is unconfirmed. Use the matching snapshot directly for the tap, and independently require progress fields and an action on notification 10 in Android’s package-filtered, redacted report.
- [Single-snapshot run](https://github.com/Skyspeedy/FossEdit/actions/runs/52849963694), harness `503983ec37d1eb52029c5acdcb0dce48730c2f9f`: in-app cleanup passed. The notification showed **Finished** while the test was still looking for Cancel. This did not test cancelling or validate that output. Use a longer synthetic workload for the cancellation and timeout window, then undo the extra footage before the same 16-second completion check. FFprobe verified the local extension (160.023 s H.264 with AAC, about 121 MiB).

- **[Android 15 background checks passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52851393782)** with the longer test timeline, harness `c47d1d22c9753db5e98e2771708d12cf3e5584c7`, #8 → #10. Verified denied-notification continuation, Home, media-processing service, in-app cancellation, notification progress bar and step, notification cancellation and cleanup. Force-stop reported interruption and reopened the saved project. Android’s shortened media-processing timeout stopped the job and produced the failure notification and message. Two Undo steps restored a 16 s timeline. Background completion, notification return, service shutdown, 384 decodable 720p frames with fine detail, AAC decoding, one new MP4 and unchanged hashes of both sources passed. RMX3834 remains untested for this stage.

### Stage 5C — protected recovery copies

- Added searchable per-source **Off** (default), **Low resolution** and **Full quality** choices, with estimated and saved storage costs. Stage and verify a complete 360p-box proxy or exact original in private project storage outside the cache. Include cut footage. Never recover from an ordinary preview cache entry. Cache and history cleanup retain recovery files and their original references. Turning protection off requires a separate confirmation, a matching original and a durable project commit. Uninstall, Clear storage and project deletion remove protection. [Phone checklist](PHONE-ONLY.md) prepared.
- `FEIX` v4 reads v1–v3 with no protection by default. Retain the clip and history schemas, branches and cursor; never put recovery records or files into portable backups or project duplicates. Protected relinks verify original content before updating the whole project. After relink options, a verified temporary session can substitute saved copies for missing sources, sharing the same cuts for playback and export. Every low-resolution export requires a warning and confirmation. Recheck original and recovery contents before export.
- **87 local JVM tests passed** including the frozen v4 fixture, grant and file retention, cancelled verification, same-length changes, cache isolation, relinking with Redo, failed removal, backup exclusion and export consent. API 36 resources, Kotlin/Compose, 356 string references, 9 Python checks and signed workflow lint passed. Emulator and RMX3834 behavior remain to be checked separately.

### Stage 5C build #11 — 2026-12-30

- [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52852912061) passed for `58d88e246efff5caada45cd249659d990293dec8` on the standard hosted runner. [Download 5C #11](https://github.com/Skyspeedy/FossEdit/actions/runs/52852912061/artifacts/18283771219) (expires 2027-01-13 22:30 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52852912061/artifacts/18283582026): 87 tests passed, 0 failed or ignored. Lint: 0 errors, 41 warnings and 2 hints.
- Independently verified the six-file distribution, source pointer, licenses, checksum, `org.fossedit.app.debug`, version **20011**, pinned v2/v3 signer, permissions, private provider, service types and backup exclusions. APK **15,575,472 bytes**, SHA-256 `bb558eb3438a32c42f8637ec906d1f4df1c62f5d7b05f696ae0cf4b557568e34`.
- Prepared a manual #10 → #11 test using synthetic footage. Local controls checked the full 192-frame 360p fixture, 74 selectors against resources, disabled buttons, relink order, private-file checks and filtered errors. The long cancellation fixture is shared with 5B. [RMX3834 checklist](PHONE-ONLY.md#test-stage-5c--recovery-copies) pending.
- **[Android 15 #10 → #11 passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52853992837)**, harness `8f5020c850cd5a637b732e0d138ac89cc4090e48`. Cancel stopped generation, released the service and left no protected or partial file. Redo survived the update. Verified storage amounts, reboot, pixel-identical original 720p trim, protected-file retention through cache cleanup, removal disabled while missing, relink first, temporary recovery and Undo restoring the trimmed tail. Cancelling the warning created no output. Confirming a new warning produced 192 frames at 360p with AAC. Relink kept Redo. Cancelled and confirmed removals, full-copy byte equality, restart and full recovery export with all 192 original frames and decodable AAC passed. Separate outputs and unchanged synthetic sources. No physical-phone result inferred.

### Stage 6 plan

- **6A:** non-destructive crop and quarter-turns on the piece at the playhead; project aspect ratio and solid backgrounds; one shared geometry for preview, stills and export. Preserve old projects, backups, history, proxies and explicit recovery sessions. Verify a signed upgrade, cut boundaries and generated pixel patterns.
- **6B:** basic speed and freeze frames, source/time mapping, trims, sound and duration. **6C:** reverse with measured resource limits, cancellation, cleanup and playback/export agreement. **6D:** transition add/edit on junction tap, preserving rolling cuts and reorder; handle shortened overlaps and undo. Keep separate test builds and phone records. No optional pre-rendering without measurements.

### Stage 6A — framing

- `timeline.framing` applies crop, clockwise quarter-turns, fit/fill on one piece and project-wide canvas/background together. Added searchable controls with a scaled playhead still, shared layout for thumbnails, scrubbing, playback and export, cut-specific Media3 effects, and encoder checks and output verification against the edited canvas. A framed timeline cannot use compressed video copy or silently drop framing from preview. Playback proxies remain separate from export.
- Versioned [project formats](PROJECT-FORMAT.md#stage-6a-framing): FEIX v5, FECL/FEDL v2 and FEBA v2 with earlier readers and mixed immutable records. **98 JVM tests passed locally**, including frozen legacy and new fixtures, both history branches, relinking, recovery projection, proxy limits, duplicate/trim/split/join/roll, edge bounds, orientation, aspect presets, fill and sample-copy exclusion. API 36 resource link and Kotlin/Compose compilation passed, 392 string references resolved. Nine Python tests, both workflow lint checks and synthetic six-file packaging passed.

### Stage 6A build #12 — 2026-12-30

- [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52862334344) passed on the standard hosted runner at `da345a4a2ab020434b1c3f91a8b0f0d9d3571837`. [Download 6A #12](https://github.com/Skyspeedy/FossEdit/actions/runs/52862334344/artifacts/18286588286) (expires 2027-01-13 23:33 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52862334344/artifacts/18287725301): 98 tests passed, 0 failed or ignored. Lint: 0 errors, 44 warnings and 2 hints.
- Independently verified distribution contents, licenses, source pointer, ZIP, APK checksum, test certificate, v2/v3 signature, version **20012**, package, permissions, private provider, service types and disabled backup. APK **15,641,008 bytes**, SHA-256 `5f0e2da3ef22467c393cc6fa0b7233896a08e9d4c145b7ac707ca7240742b155`.
- Prepared #11 → #12 emulator checks. Local FFmpeg controls passed four asymmetric patterns and negative controls, simulated player-region extraction and frame indices 0, 191, 192 and 383 in a generated square MP4. Android pixel checks and [physical RMX3834 tests](PHONE-ONLY.md#test-stage-6a--framing) pending.
- [First framing run](https://github.com/Skyspeedy/FossEdit/actions/runs/52863210706), harness `b51214e4e10cae2e20382a107f9e460757edc699`: installation, saved Redo, Find, cancel and rotation controls passed. The app was running and the audio peaks were visible. The test stopped before sampling any picture: the windows-only report did not confirm focus. Check the full window manager focus line and the active UI root package before sampling. No app rebuild.
- **Skip #12.** [Android 15 pixel test](https://github.com/Skyspeedy/FossEdit/actions/runs/52864507100), harness `25545f4e78061654f9f00bffae78e9cf5cb63e3e`, confirmed focus. The rotated picture filled only the central 31% × 32% of the intended portrait canvas. The default inner source fit followed by the shader fit predicts 63 × 113 in a 201 × 357 preview, matching the observed bounds. Use the edited surface directly for framed playback and restore the normal source fit when unframed. The run stopped before export. Retest with the same chart and independent pixel checks.

### Stage 6A build #13 — 2026-12-31

- Local API 36 resource and Kotlin/Compose compile passed. Synthetic controls detected the extra inner fit for portrait and square output and accepted the full surface. [Manual signed build](https://github.com/Skyspeedy/FossEdit/actions/runs/52866435520) passed on the standard runner at `e13c63ea775bb79ff1717e26cc570de8e7b012d1`. [Download #13](https://github.com/Skyspeedy/FossEdit/actions/runs/52866435520/artifacts/18287894174) (expires 2027-01-14 00:01 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52866435520/artifacts/18289067797): 98 passed, 0 failures or ignored. Lint: 0 errors, 44 warnings, 2 hints.
- Independently verified the six-file distribution, licenses, source, APK checksum, ZIP, pinned v2/v3 signer, `org.fossedit.app.debug` version **20013**, permissions, private service and types, private provider and all backup/transfer exclusions. APK **15,641,008 bytes**, SHA-256 `dbb712e9b3e4509b2d6d8ff3aa0970d39f6b3492a92a8e31152ab6abd218939f`. Android 15 #11 → #13 and [RMX3834 checks](PHONE-ONLY.md#test-stage-6a--framing) pending.
- **Skip #13.** [Android 15 #11 → #13](https://github.com/Skyspeedy/FossEdit/actions/runs/52867397841), harness `f95970e6b1ca026df8b9d82023212272f54c6f9a`: rotated preview passed; 192 decoded MP4 frames, first/last colour checks and AAC decoding passed. The cropped square still on white also passed. Applying it to playback produced a renderer/GL error. The process remained alive. Media3 1.11.2 retains its sink on stop and can re-register the prior format when receiving a fresh empty list of global effects. Recreate the player and surface when rebuilding a framed playlist; keep them across normal playback, seeks and cuts. Show the numeric preview code on error. Further device checks pending.

### Stage 6A build #14 — 2026-12-31

- Local API 36 resource and Kotlin/Compose compile passed. [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52869208896) passed at `7227666db144d07ac0236bfe9a3929c2465e3fe5`. [Download #14](https://github.com/Skyspeedy/FossEdit/actions/runs/52869208896/artifacts/18290101574) (expires 2027-01-14 00:21 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52869208896/artifacts/18288864189): 98 tests passed, 0 failures or ignored. Lint: 0 errors, 44 warnings and 2 hints.
- Independently verified six distribution files, licenses, source pointer, ZIP, checksum, pinned single v2/v3 signer, package and **20014**, permissions, private service and provider, service types and all backup/transfer exclusions. APK **15,641,008 bytes**, SHA-256 `81e5fac57f6feab602f0f19f37738f40f7e20c2b74af4f4e8fc67620fdde5cb7`. Android 15 #11 → #14 and [RMX3834 checks](PHONE-ONLY.md#test-stage-6a--framing) pending.
- [First emulator attempt](https://github.com/Skyspeedy/FossEdit/actions/runs/52870029566/attempts/1), harness `94640f3a1eb02fbddc630d1009ad4db0aac339e1`: both APKs verified but Android SDK Manager rejected the emulator ZIP. No app test ran. Retried only the failed job on a new standard runner, using the same pins.
- **Skip #14.** [Android 15 #11 → #14](https://github.com/Skyspeedy/FossEdit/actions/runs/52870029566/attempts/2): rotated preview and 192-frame export with AAC, square draft and playback, crop, fit, fill, white background, restart and Redo passed. Distinct framing on both clips and the first proxy picture passed. Playback reached 0:16.000 but still showed Pause; the idle waveform never returned. The final preview picture and two-piece MP4 were not verified.
- In Media3 1.11.2 the preview frame-drop effect waits for the next input and discards the pending texture at the end. The video graph expects the final input timestamp back. Simulating the pinned selection rule on 192 frames at 24 fps gave a last output of 7,916,667 µs instead of the registered 7,958,333 µs at targets of 15, 24 and 30 fps. Move preview frame selection before sink registration for both framed and ordinary clips. Keep the first and known final frames, allow a decoder retry of the same timestamp and restart the interval clock on cut or seek. Export has its own cap.

### Stage 6A build #15 — 2026-12-31

- API 36 resources, Kotlin/Compose and 100 local JVM tests passed. [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52873776142) passed for `08b474452abc3567d6509d2c630679639df2d579` on the standard runner. [Download #15](https://github.com/Skyspeedy/FossEdit/actions/runs/52873776142/artifacts/18291873914) (expires 2027-01-14 00:54 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52873776142/artifacts/18292546150): 100 tests passed, 0 failures or ignored. Lint: 0 errors, 44 warnings and 2 hints.
- Verified the six distribution files, licenses, source pointer, ZIP, checksum, single pinned v2/v3 signer, package and version **20015**, permissions, private provider and service, service types and all backup/transfer exclusions. APK **15,641,008 bytes**, SHA-256 `38c3fe301f474cd227d8ef4396a38231d2b982e8079e88bdd0b7c23cbab769ac`. The #11 → #15 emulator test additionally requires Play to return and replay to restore the first piece's framing. [RMX3834 checklist](PHONE-ONLY.md#test-stage-6a--framing) pending.
- **Skip #15.** [Android 15 #11 → #15](https://github.com/Skyspeedy/FossEdit/actions/runs/52874593618), harness `620c4de159a656d10f6b5f1f5a39abc6469ee9de`: update, Redo, restart, rotation, crop, square, background, fit and fill passed. Proxy playback changed framing across the joined cut, returned to Play, and showed the expected last picture. Both MP4s passed size, duration, orientation, first/last colours per cut, 192/384-frame decoding and AAC checks. After export at the end, tapping Play did not produce a visible Pause. The test stopped before sampling replay or rechecking the source hash.
- Export rebuilds the player. Media3 1.11.2 `MediaPeriodQueue` clamps a restored end position to duration minus one microsecond; `ExoPlayerImplInternal` requires reaching duration to report ended. Check the editor's saved end position too when starting playback, including after proxy verification. Pause at completion so a later seek does not start playing by itself.

### Stage 6A build #16 — 2026-12-31

- Local API 36 resources and Kotlin/Compose compile passed. [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52877795939) passed at `64cfdd9c2d169e88c0e54b6f7ad5baeedcb54824`. [Download #16](https://github.com/Skyspeedy/FossEdit/actions/runs/52877795939/artifacts/18294445268) (expires 2027-01-14 01:24 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52877795939/artifacts/18293951463): 100 tests passed, 0 failures or ignored. Lint: 0 errors, 44 warnings and 2 hints.
- Independently checked six distribution files, licenses, source pointer, ZIP, checksum, single pinned v2/v3 signer, package and **20016**, permissions, private service and provider, service types and backup/transfer exclusions. APK **15,641,008 bytes**, SHA-256 `e9f94476cb39100b201d473ecdad8bfd8891322c9e41d06c3683469eee5c5b99`. The #11 → #16 emulator check requires the rebuilt preview at the saved end before testing Play, Pause, first-piece pixels and the original digest. [RMX3834 checklist](PHONE-ONLY.md#test-stage-6a--framing) pending.

- [Android 15 #11 → #16](https://github.com/Skyspeedy/FossEdit/actions/runs/52879026249) passed on the standard runner, harness `f9e21f764e2d3e0450b75fe37a7a59be25528b22`. Verified both pins, update, Redo, Find, cancel, rotation, square crop and white background, Fit, Fill and history after restart. The proxy changed framing at the joined cut and returned to Play with the correct last picture. Both MP4s passed dimension, duration, first and last colour samples per piece, 192/384-frame decoding and AAC decoding. After the second export, the rebuilt preview showed the saved end; Play then Pause returned to the first piece with the correct picture. Two distinct outputs, original SHA-256 unchanged.

### Stage 6B — speed and freeze

- `timeline.speed` sets 0.5×, 1× or 2× on the piece at the playhead. Sound pitch follows speed. `timeline.freeze` inserts a separate silent hold or resizes one. Choose the nearest available frame **inside the cut** using a bounded scan, separately from where the moving footage resumes. The editor shows a draft and the resulting length. Source-time trim handles, played-time rolls, waveform ranges, recovery, framing, Undo and Redo share the time map. [Phone checklist](PHONE-ONLY.md#test-stage-6b--speed-and-freeze).
- [Formats](PROJECT-FORMAT.md#stage-6b-timing): FEIX v6 and FECL/FEDL/FEBA v3. Independent fixtures include mixed v1/v3 records with a three-clip insertion on Redo and a v3 backup. Read old layouts without changing old records. Check both picture and sound lengths before publishing a retimed MP4 with audio.
- Isolated probe of the pinned Media3 Sonic PCM implementation: synthetic stereo pulses at 44.1 and 48 kHz, 8 and 120 seconds, 0.5× and 2× with pitch following speed. All pulses detected; maximum offset and length discrepancy one sample. Retained short arrays were 59,664–69,376 bytes, without growth between the two test lengths. This excludes player, application, decoder, encoder and GPU costs. [Bitmap limits](BUILD-NOTES.md#stage-6b-speed-and-freezes) are allocation bounds, not measurements of total memory.
- Local FFmpeg controls accepted normal, 0.5×, 2× and 2× → silent red-centre hold → 0.5× fixtures (maximum marker error 21 ms); rejected a deliberate 170 ms sound offset, incorrect pitch and a missing held marker. A separate 2× control accepted 192 uncapped and 120 capped frames in four seconds and rejected swapped cap labels. Simulated preview checks distinguished held and resumed pictures. These are harness checks, not Android results.
- Local API 36 resources, Kotlin/Compose and 114 JVM tests passed, including timing boundaries, variable sample order, roll and split arithmetic, preview and export limits, recovery projection and old/new project history.

### Stage 6B build #17 — 2026-12-31

- [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52880686083) passed on the standard runner at `0596427212507d77b126329ae726501f7dad5b19`. [Download #17](https://github.com/Skyspeedy/FossEdit/actions/runs/52880686083/artifacts/18294034465) (expires 2027-01-14 01:45 UTC). [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52880686083/artifacts/18295101407): 114 tests passed, 0 failures or ignored. Lint: 0 errors, 47 warnings and 2 hints.
- Independently verified six distribution files, licenses, source pointer, ZIP, checksum, single pinned v2/v3 signer, package and **20017**, permissions, private provider and service, service types and backup/transfer exclusions. APK **15,681,968 bytes**, SHA-256 `5c800225ae735d385296ec49929a9aa5d0ce644c54d2ba295861ca4e4ffe1948`.
- The [timing harness](tools/timing_suite.py) uses generated flashes and clicks for #16 → #17. Local checks passed for 64 selectors, workflow lint, nine Python tests, capture guards, numeric resource counters and VFR decoding. The 240-frame synthetic mixed movie passed; a control holding the frame just before the intended cut failed as expected. Android 15 run and [RMX3834 checks](PHONE-ONLY.md#test-stage-6b--speed-and-freeze) pending.
- [First Android 15 timing run](https://github.com/Skyspeedy/FossEdit/actions/runs/52881866745) verified the pinned update, Redo and the original 192-frame fixture (all eight clicks and flashes aligned). Original PSS/cache snapshot: 101,220/24 KiB. The test stayed in Find: the case-insensitive `Speed` selector also matched its own `speed` query before the result. Use the `slow` search alias instead. Edited playback and exports not reached. Retest the same APK.
- [Second timing run](https://github.com/Skyspeedy/FossEdit/actions/runs/52882930891): Find, Cancel and 2× playback reached the end (5.93 s including test latency for 4 s). Uncapped 2× MP4: 192 frames, all eight markers, doubled pitch, maximum timing error 5 ms. After choosing 30 fps and tapping Apply, the next export button could not be found. Process alive and display awake, editor not focused; the other window was not identified. Use the enabled button's safe upper area, identify only fixed window categories on failure and require the applied and reset summaries in the same process. Capped, mixed and freeze checks still pending.
- [Third timing run](https://github.com/Skyspeedy/FossEdit/actions/runs/52884685818): repeated the 192-frame 2× result within 5 ms. The upper part of the enabled Apply button also opened the launcher. Bringing the editor back revealed the still-open Export settings dialog. The new cap was **not** confirmed. Move the shared export/proxy actions below the title, clear of the bottom edge; handle system insets explicitly and let the summary and estimate scroll on short screens. Retest using a normal tap and require the same process and applied summary before each export.

### Stage 6B build #18 — 2026-12-31

- Header actions passed local API 36 resource linking, Kotlin/Compose and 114 JVM tests. [Manual build](https://github.com/Skyspeedy/FossEdit/actions/runs/52887772880) at `d9de977aff109e6f6f77298d77313a9d2a1bbaa9` passed on the standard runner. [Reports](https://github.com/Skyspeedy/FossEdit/actions/runs/52887772880/artifacts/18298452308): 114 tests, none failed or ignored; lint 0 errors, 47 warnings and 2 hints.
- [Download #18](https://github.com/Skyspeedy/FossEdit/actions/runs/52887772880/artifacts/18298054311) (expires 2027-01-14 02:42 UTC). Independently checked six files, ZIP, checksum, source, licenses, sole pinned v2/v3 signer, package and **20018**, permissions, private service and provider, backup and transfer exclusions. APK **15,681,968 bytes**, SHA-256 `85c0541af55b614c845da7ecb36daa5512cdd4b1782c9621f9f61b7a9d4f9ff4`.
- #16 → #18 harness now requires Apply in the header, a centre tap, continued focus, the same process, the applied 30 fps summary and the independent reset. Local simulated checks rejected an old footer, disabled button, lost focus, changed process and swapped summaries. Record each synthetic MP4’s bytes and duration. Android and [physical phone](PHONE-ONLY.md#test-stage-6b--speed-and-freeze) results pending.
