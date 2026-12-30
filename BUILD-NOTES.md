# Stage-1 build choices and checked official references

Checked on **2026-12-30**. Published metadata is not proof of a successful build; use `PROGRESS.md` for executed results.

| Component | Pin | Reason |
| --- | --- | --- |
| Android min / compile / target | 26 / 36 / 36 | Android 8+; API 36 supports the chosen libraries without starting an API-37 migration. |
| Android Gradle plugin | 8.13.2 | Officially supports API 36.1 and Kotlin 2.3. AGP 9's built-in-Kotlin migration is unnecessary for this small stage. |
| Gradle / OpenJDK | 8.13 / 17 | AGP 8.13's documented compatible build pair. |
| SDK build tools | 35.0.0 | AGP 8.13 documented default/minimum. |
| Kotlin / Compose compiler plugin | 2.3.21 / 2.3.21 | Matched compiler/plugin versions. |
| Compose BOM | 2026.03.00 | Compatible pinned UI generation; the newest 2026.12 BOM requires API 37 / AGP 9. Do not mix BOM versions. |
| Activity Compose / KTX | 1.12.4 | Published AAR metadata: compile API 36, AGP 8.9.1+. |
| Lifecycle runtime Compose / ViewModel KTX | 2.10.0 | Published AAR metadata compatible with this stack. |
| Media3 ExoPlayer/UI/Transformer | 1.11.2 | Current stable bug-fix release; all modules kept aligned. AAR metadata requires compile API 36. |
| Coroutines Android | 1.10.2 | Pinned Android/main-thread dispatch + I/O/cancellation. |
| Unit-test JUnit | 4.13.2 | Test only; no media fixtures or test videos. |

Google Maven artifact metadata and Kotlin's Maven Central POM were read to check version existence. AAR metadata for the platform/UI dependencies was inspected for compileSdk/AGP requirements. [CI run #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293) subsequently compiled this pinned stack and passed unit tests, Android lint, APK packaging and package/signature verification. This establishes a successful debug build, not device behavior or a full dependency/security/release audit. Gradle 8.13's out-of-date notice and remaining lint warnings are disclosed in [PROGRESS.md](PROGRESS.md); reassess the build stack before a production release rather than silently removing the warnings.

## References

- [AGP 8.13 compatibility and Kotlin support](https://developer.android.com/build/releases/past-releases/agp-8-13-0-release-notes)
- [Current AGP releases](https://developer.android.com/build/releases/gradle-plugin)
- [Compose compiler setup/version alignment](https://developer.android.com/develop/ui/compose/compiler)
- [Media3 releases](https://developer.android.com/jetpack/androidx/releases/media3)
- [Transformer setup, threading, listeners, progress and cancel](https://developer.android.com/media/media3/transformer/getting-started)
- [Transformer source at the pinned tag](https://github.com/androidx/media/tree/1.11.2/libraries/transformer)
- [Supported formats and HDR restrictions](https://developer.android.com/media/media3/transformer/supported-formats)
- [Android document access](https://developer.android.com/training/data-storage/shared/documents-files)
- [Shared media / app-owned MediaStore output](https://developer.android.com/training/data-storage/shared/media)
- [GitHub artifact downloads](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts)
- [F-Droid inclusion policy](https://f-droid.org/docs/Inclusion_Policy/)

## CI / supply-chain boundaries

Action refs are full commits resolved from official release tags: checkout v7.0.1, setup-java v6.3.0, gradle/actions v6.5.0, upload-artifact v7.0.2. The annotated Gradle-actions tag was dereferenced to its commit. Only `ubuntu-24.04` standard GitHub-hosted runners are allowed. No self-hosted runner, proprietary SDK, Firebase/Play Services or supplied CI secret is configured.

The code uses Media3's unstable Transformer APIs deliberately, with explicit opt-in. API/behavior changes need regression tests before a version bump. Encoder fallback is disabled and any reported transformation fallback aborts instead of silently lowering quality/tone-mapping HDR.

The workflow intentionally has no push trigger, build scans, cache upload, dependency-graph submission, release publishing or signing-key upload. Android Gradle downloads tools/dependencies from their official repositories. F-Droid source-build/license review is still separate from a GitHub build and is not claimed complete.
