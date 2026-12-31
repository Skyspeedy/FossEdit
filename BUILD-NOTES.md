# Android test build choices and checked official references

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
| Media3 ExoPlayer/UI/Transformer/Effect | 1.11.2 | All modules kept aligned. AAR metadata requires compile API 36. 2A uses Effect directly to fit clips to the first canvas. |
| Coroutines Android | 1.10.2 | Pinned Android/main-thread dispatch + I/O/cancellation. |
| Unit-test JUnit | 4.13.2 | Test only; no media fixtures or test videos. |

Google Maven metadata and Kotlin's Maven Central POM were checked. [Stage-1 CI run #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293) compiled the stage-1 configuration and passed unit tests, Android lint, APK packaging and package/signature verification. See [PROGRESS.md](PROGRESS.md) for the separate 2A evidence, the Gradle 8.13 currency notice and remaining stage-1 lint warnings.

## References

- [AGP 8.13 compatibility and Kotlin support](https://developer.android.com/build/releases/past-releases/agp-8-13-0-release-notes)
- [Current AGP releases](https://developer.android.com/build/releases/gradle-plugin)
- [Compose compiler setup/version alignment](https://developer.android.com/develop/ui/compose/compiler)
- [Media3 releases](https://developer.android.com/jetpack/androidx/releases/media3)
- [Transformer setup, threading, listeners, progress and cancel](https://developer.android.com/media/media3/transformer/getting-started)
- [Transformer source at the pinned tag](https://github.com/androidx/media/tree/1.11.2/libraries/transformer)
- [Supported formats and HDR restrictions](https://developer.android.com/media/media3/transformer/supported-formats)
- [Android document access](https://developer.android.com/training/data-storage/shared/documents-files)
- [Media3 multiple assets](https://developer.android.com/media/media3/transformer/multi-asset) and [trim and edit-list behavior](https://developer.android.com/media/media3/transformer/transformations)
- [ExoPlayer video effects at 1.11.2](https://github.com/androidx/media/blob/1.11.2/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayer.java), [frame dropping](https://github.com/androidx/media/blob/1.11.2/libraries/effect/src/main/java/androidx/media3/effect/FrameDropEffect.java) and [aspect-preserving short-side presentation](https://github.com/androidx/media/blob/1.11.2/libraries/effect/src/main/java/androidx/media3/effect/Presentation.java). Configure effects before preparing the player. Rebuild the player for direct playback on a preview pipeline error.
- [MediaMetadataRetriever](https://developer.android.com/reference/android/media/MediaMetadataRetriever) (scaled retrieval from API 27), [MediaCodec](https://developer.android.com/reference/android/media/MediaCodec), [memory information](https://developer.android.com/reference/android/app/ActivityManager.MemoryInfo), and [thermal status](https://developer.android.com/reference/android/os/PowerManager) (API 29+).
- [Android app signing](https://developer.android.com/studio/publish/app-signing) and [apksigner](https://developer.android.com/tools/apksigner)
- [Environment restrictions](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments) and [Actions secrets](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)
- [Shared media / app-owned MediaStore output](https://developer.android.com/training/data-storage/shared/media)
- [GitHub artifact downloads](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts)
- [F-Droid inclusion policy](https://f-droid.org/docs/Inclusion_Policy/)

## CI / supply-chain boundaries

Action refs are full commits resolved from official release tags: checkout v7.0.1, setup-java v6.3.0, gradle/actions v6.5.0, upload-artifact v7.0.2. The annotated Gradle-actions tag was dereferenced to its commit. Only `ubuntu-24.04` standard GitHub-hosted runners are allowed. The `fossedit-test` environment restricts the two signing secrets to `main`; the workflow references them only in the post-build signing step. See [TEST-SIGNING.md](TEST-SIGNING.md). The test ID must be `org.fossedit.app.debug`, with version code 20,000 plus the continuing workflow run number. Changing that workflow must preserve an increasing version code.

The code uses Media3's unstable Transformer APIs deliberately, with explicit opt-in. API/behavior changes need regression tests before a version bump. Format fallback is disabled and any reported transformation fallback aborts instead of silently lowering quality/tone-mapping HDR. Media3 prefers hardware encoders where available. From 2C, a video encoder initialization/unsupported-format error on hardware can trigger one same-settings retry using an available software encoder. The selector uses Media3 Common’s compile dependency Guava (published 1.11.2 POM: 33.3.1-android).

The workflow intentionally has no push trigger, build scans, cache upload, dependency-graph submission, release publishing or signing-key upload. Android Gradle downloads tools/dependencies from their official repositories. F-Droid source-build/license review is still separate from a GitHub build and is not claimed complete.

## Stage 3 local storage

The [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files) handles local originals and portable backups. Use [CreateDocument](https://developer.android.com/reference/androidx/activity/result/contract/ActivityResultContracts.CreateDocument) to request a new file. Require an empty, seekable output, flush and sync, and try [deleteDocument](https://developer.android.com/reference/android/provider/DocumentsContract#deleteDocument(android.content.ContentResolver,%20android.net.Uri)) for a failed write to the newly created file. A forcibly stopped process can leave a partial backup; a complete checksum and end of stream are required on restore. Private copies use an app-only [content provider](https://developer.android.com/guide/topics/manifest/provider-element), with no external grants or storage permission. No extra dependency or server is needed.

## Stage 4 proxy generation

Reused the pinned [Media3 transformation pipeline](https://developer.android.com/media/media3/transformer/transformations) and [Presentation](https://developer.android.com/reference/androidx/media3/effect/Presentation) with scale-to-fit display dimensions. [ExoPlayer clipping](https://developer.android.com/media/media3/exoplayer/media-items) uses the same cut times on full-length previews and original footage. [Transformer cancellation](https://developer.android.com/reference/androidx/media3/transformer/Transformer) does not delete its output; clean pending files explicitly. Resume is per completed video, since partial export resume has track and composition limits. Check available space throughout encoding in the dedicated [private cache](https://developer.android.com/training/data-storage/app-specific). No new dependency or permission.

## Stage 5A output capabilities

Reviewed [MediaCodecInfo](https://developer.android.com/reference/android/media/MediaCodecInfo.VideoCapabilities), [MediaExtractor](https://developer.android.com/reference/android/media/MediaExtractor), [Transformer formats and HDR limits](https://developer.android.com/media/media3/transformer/supported-formats), [video settings](https://developer.android.com/reference/androidx/media3/transformer/VideoEncoderSettings.Builder), [frame limits](https://developer.android.com/reference/androidx/media3/transformer/EditedMediaItem.Builder), [trim privacy](https://developer.android.com/media/media3/transformer/transformations) and [conversion results](https://developer.android.com/reference/androidx/media3/transformer/ExportResult). Also checked the pinned 1.11.2 Transformer sources. `DefaultMuxer` supplies the MP4 track list. Filter per encoder by input surface, SDR profile, variable bitrate mode, dimensions (encoded landscape for portrait), rate and target bitrate. Recheck before encoding; a codec can still fail at runtime. The video-frame cap runs on decoded frames; force decoding even for a rate-only edit. A matching single source with a sync sample exactly at the selected start can use compressed video copy. Do not request edit-list trimming. Do not convert detected HDR. No new dependencies or permissions.

## Stage 5B background work

Only explicit long actions start a [foreground service](https://developer.android.com/develop/background-work/services/fgs/launch), while the user is in the app. [Service types](https://developer.android.com/develop/background-work/services/fgs/service-types): on API 35+ select `mediaProcessing` for exports and proxies; use `dataSync` for local file transfers and earlier media work on API 29–34. API 26–28 use the two-argument `startForeground`. Wait for foreground startup before beginning work. Use an immediate notification where available, an immutable job-specific Cancel action and a [bounded partial wake lock](https://developer.android.com/develop/background-work/background-tasks/awake/wakelock/set). [Notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission) is optional; Android may hide the notification. Stop on [system timeout](https://developer.android.com/develop/background-work/services/fgs/timeout) or the five-hour app limit. The OS budget can run out sooner. `START_NOT_STICKY` and the interruption flag avoid replaying jobs after process death. No new dependency.

## Stage 5C recovery files

Reuse [private app files](https://developer.android.com/training/data-storage/app-specific#internal) under `noBackupFilesDir`, the read-only project provider, existing cache limits and whole-file proxy builder. Staging a low copy can need both a cached proxy and an independent protected file. Original and copy digests are streamed on the I/O dispatcher. Full copies and verification use the local file service type; creating a proxy uses media processing on API 35+. No new permissions or dependencies. See [format and migration details](PROJECT-FORMAT.md).

## Stage 6A framing

Reviewed [CompositionPlayer](https://developer.android.com/media/media3/transformer/compositionplayer) and the pinned Media3 1.11.2 sources. Keep the existing ExoPlayer clip clock, decoder measurements, audio focus and diagnostics settings. For framed timelines use the [video renderer](https://developer.android.com/reference/androidx/media3/exoplayer/video/MediaCodecVideoRenderer) stream boundary and [VideoSink](https://developer.android.com/reference/androidx/media3/exoplayer/video/VideoSink) to switch effects when the decoder reaches each cut. Using a playlist listener on the UI thread could apply the previous piece's crop to queued frames. Recheck these unstable APIs on any Media3 update.

One project-authored SDR [GlEffect](https://developer.android.com/reference/androidx/media3/effect/GlEffect) draws the cropped, rotated rectangle against the selected background using one [shader output texture](https://developer.android.com/reference/androidx/media3/effect/BaseGlShaderProgram) per active program. This is not a total GPU memory estimate. The same layout drives Transformer and playback, plus scaled draft stills and thumbnails. Keep framing mandatory even when optional preview quality effects fail. Recheck edited dimensions and require encoding for all framed video. No new dependency or permission.

On framed timelines, size the surface to the edited canvas. [PlayerView](https://developer.android.com/reference/androidx/media3/ui/PlayerView) can report the decoder's input aspect even after an effect changes it. Disable the second, source-based fit inside that surface with `RESIZE_MODE_FILL`. This is independent of the editor's Fit/Fill choice, which the shader applies inside the canvas. Restore `RESIZE_MODE_FIT` for unframed playback, including after Undo.

For a replacement framed or scaled playlist, create a new player and surface so the old video graph cannot retain the previous surface format. Keep the same graph during ordinary playback and seeking. Apply the optional preview frame budget to decoded buffers **before** they enter the graph. Media3 1.11.2's `PlaybackVideoGraphWrapper` waits for the last registered timestamp, while the default look-ahead `FrameDropEffect` can omit that frame. Use `skipOutputBuffer` for intentional skips rather than counting them as decoder drops. Keep first and known last frames and reset on seek. Export uses the separate `EditedMediaItem` frame cap.

## Stage 6B speed and freezes

Reviewed the 1.11.2 [EditedMediaItem builder](https://developer.android.com/reference/androidx/media3/transformer/EditedMediaItem.Builder), [audio renderer](https://developer.android.com/reference/androidx/media3/exoplayer/audio/MediaCodecAudioRenderer), [external image decoder](https://developer.android.com/reference/androidx/media3/exoplayer/image/ExternallyLoadedImageDecoder) and [asset loader](https://developer.android.com/reference/androidx/media3/transformer/DefaultAssetLoaderFactory) against the pinned sources. No new library or permission. The existing player remains configured without platform diagnostics.

- A shared integer time map converts the edited playhead to a clipped decoder position and back. Moving video keeps source timestamps in preview. The decoded PCM sink changes playback speed and pitch together at output stream boundaries. Disable compressed audio passthrough and offload on these timelines. Media item changes also set the standalone clock for silent video and stills. On export, apply each moving piece's `SpeedProvider` before frame limiting. Probe the edited rate independently of proxy controls. Check both track durations before publishing a retimed MP4 with audio.
- For a freeze, scan presentation timestamps from the preceding sync sample through the next sync sample with [MediaExtractor](https://developer.android.com/reference/android/media/MediaExtractor), up to 4,096 samples. Select the closest timestamp inside the cut; a missing or unbounded selection disables Apply. Save the selected source millisecond separately from the cut where movement resumes. Read it with [MediaMetadataRetriever](https://developer.android.com/reference/android/media/MediaMetadataRetriever) from the original or the verified recovery projection.
- Decode one full-size freeze at a time. A shared queue also covers draft pictures and thumbnails, which require full-size decoding on Android 8.0. Check actual metadata before full-size requests; reject sources over 2,073,600 pixels and returned bitmap allocations over 8,294,400 bytes. A preview-only canvas bitmap is limited to a 1,024-pixel long edge; export uses the video effect path. The synthetic image address contains only the cut number and can be resolved only in its own in-memory timeline. Stills use up to 24 fps for output. No additional still or intermediate movie file is created by this operation. A bitmap lacks a video decoder name, so use the actual encoder result when reporting video conversion.
- These bounds cover individual bitmaps, not total memory, concurrent decoder/encoder resources, driver memory or the managed heap. The ordinary cache and temporary export space checks still apply. See [progress](PROGRESS.md) for measured results and separate physical phone checks.

## Android 15 update check

The separate manual [device check](.github/workflows/android-device.yml) runs only on a fresh standard GitHub Ubuntu runner. It downloads fixed, short-lived test artifacts, verifies APK digests and the public certificate pin, then installs in ascending order on a temporary Android 15 x86_64 emulator. It needs read permission for those artifacts, no signing environment or private app data. The script rejects a local run. Its FFmpeg-generated charts with silence or test clicks, emulator storage and UI XML live only on the runner. Nothing is uploaded. This is a regression check, separate from physical phone testing. The pinned test requires the artifacts to still be available.

The framing suite checks generated colour patches on both sides of a cut and in the edited MP4. It reads the focused test display in memory on the disposable emulator and samples only the preview area. No image, raw log or file path is emitted. Official references: [GitHub runner acceleration](https://docs.github.com/en/actions/reference/runners/github-hosted-runners), [Android Emulator command line](https://developer.android.com/studio/run/emulator-commandline), [graphics acceleration](https://developer.android.com/studio/run/emulator-acceleration), [ADB install and update](https://developer.android.com/tools/adb).

The [timing suite](tools/timing_suite.py) pairs flashes with 40 ms, 900 Hz clicks in an eight-second chart. Check 2× with and without a 30 fps cap, 2× then 0.5×, and the same pair with a two-second hold. Independently decode MP4 timestamps, colours and PCM; require all eight markers, expected pitch, silence during the hold and at most 85 ms error against the edited clock and between tracks. Check preview wall time and the held/resumed picture in the focused test window. UI sampling includes startup and automation delays. The emulator has no audio output; check audible preview sync on the phone. Process PSS and cache readings are snapshots, not peaks or physical-device measurements.
