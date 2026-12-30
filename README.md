# FossEdit — stage 1 prototype

An open-source Android video editor in small, user-tested stages. **This is a test build, not a finished editor or an F-Droid release.** Working name and application ID are not cleared for a public production release.

## Stage 1 only

- Import one local SDR video through Android's system picker.
- Preview with play, pause and seeking.
- Export a **new H.264/AAC MP4** locally in **Movies/FossEdit**; the original is opened read-only.
- Honest per-step progress, safe cancellation, partial-output cleanup and clear errors.
- Typed named actions shared by the buttons and future integrations; no AI integration now.

**Not included:** timeline edits, projects, search/sorting, extra performance controls, proxies/recovery copies, captions, audio editing, filters or cloud services. These remain in later stages. See [SPEC.md](SPEC.md) and [PROGRESS.md](PROGRESS.md) for the actual scope/status.

## Get the APK using only your phone

**[Download stage-1 test build #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293/artifacts/18246110937)** (sign in to GitHub; ZIP expires 2027-01-13). Extract it, then open `FossEdit-stage1-debug.apk`. Follow [PHONE-ONLY.md](PHONE-ONLY.md) for installation and the test checklist. No computer or signing key is needed.

[CI run #3 passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293): 16 unit tests, Android lint, debug APK, packaged-permission/license checks and signature verification. **The user reported that the core phone checks passed** on RMX3834 / Android 15. Coverage, remaining checks, warnings and exact source/checksum are recorded in [PROGRESS.md](PROGRESS.md). This is not a production release.

GitHub Actions uses only a standard GitHub-hosted Ubuntu runner and builds only after an explicit manual request. The owner supplied the required post-audit source/build/artifact approval; no private keys, passwords or personal videos were uploaded.

## Important test-build limits

- Android **8+** (API 26); one tested phone does not establish compatibility with every Android version or codec.
- Start with a short, ordinary SDR camera clip, one video track and at most one audio track. HDR/protected/ambiguous multi-track input is rejected rather than silently changed. Other formats depend on this phone's codecs.
- Keep FossEdit visible during export. Leaving it cancels unfinished cancellable work safely; the short final publishing step cannot be canceled and may finish if already started. Background export and notifications are stage 5. Rotation is intended to retain the active ViewModel, not save a project. A process kill does not resume export or restore the selected video.
- Media3 may copy compatible H.264/AAC samples without re-encoding, or encode when needed. Export is not a promise of bit-identical input or universal codec support. Fallbacks are rejected; temporary output receives basic track/duration/dimension checks, not a full visual or privacy audit.
- Temporary space **and** space for the new MP4 are required. Low-space checks are best-effort; cancellation/error cleanup failures are shown rather than hidden.
- Default metadata removal is **not implemented/verified yet**. Treat test exports as potentially identifying. See [PRIVACY.md](PRIVACY.md).
- The app manifest intentionally has **no Internet permission**, accounts, analytics, ads or API keys. No user video is used in CI. Android 8–9 alone request legacy write permission to save the new local file; newer Android versions do not need it.
- CI debug keys are generated on the runner and are never uploaded. Another CI build may have a different key: uninstall the earlier **FossEdit (test)** before installing if Android reports a signature conflict. Clearing/uninstalling discards app-private data; a stable production signing/backup plan is required before the early release.

## Build and check

The test build recipe is [.github/workflows/android-test.yml](.github/workflows/android-test.yml): OpenJDK 17, Gradle 8.13, Android SDK 36 / build tools 35.0.0. See [test signing and encrypted phone backup](TEST-SIGNING.md). It runs:

```text
python3 tools/check_source.py
python3 -m unittest discover -s tools -p 'test_*.py'
gradle --no-daemon --console=plain :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python3 tools/check_apk.py app/build/outputs/apk/debug/app-debug.apk
```

The host also verifies the APK signature and uploads only the exact debug distribution files and test/lint reports, never the Gradle home or debug keystore. No Gradle build scan, dependency-graph submission, remote build cache or automatic push-triggered workflow is enabled. Gradle itself is installed by the pinned setup action, so no opaque wrapper JAR is committed. Developer builds need the versions above; Android compilation is not claimed to work inside Termux.

Versions/licenses and official references are in [BUILD-NOTES.md](BUILD-NOTES.md) and [NOTICE.md](NOTICE.md). Actual executed checks, CI links and remaining phone tests belong in `PROGRESS.md`, not assumptions in this README.

## License

Project-authored code/artwork: **GPL-3.0-or-later**, no warranty. You may redistribute and modify it under [LICENSE](LICENSE). AndroidX/Media3/Kotlin dependencies retain their upstream licenses/notices. This license does not take ownership of or automatically relicense your videos/exports. Before the early release, finish the [licensing, privacy and signing gate](stages/10-early-release.md).
