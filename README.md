# FossEdit — stage 7A prototype

An open-source Android video editor in small, user-tested stages. **This is a test build, not a finished editor or an F-Droid release.** Working name and application ID are not cleared for a public production release.

## What you can try

The editor has a fixed header with Projects, Find and Export, a preview above the timeline, and a horizontally scrolling bottom tool tray. In landscape, the preview and timeline sit side by side. Tap a labeled tool for its controls. **Trim** opens the Start/End brackets. Scroll the tray to **Export settings** or find it through search. The preview settings icon sits beside the time counter. **Help and privacy** contains link checks, storage guidance and licenses.

- Start a project from a local SDR video or choose **Projects → New project**. Add clips with the system file picker. **Projects → Save project** names the project; each completed edit also saves its history.
- Select a clip, open **Trim** in the bottom tray and drag the Start/End brackets, split at the playhead, join neighboring clips, hold and drag to reorder, or delete from the timeline. **Undo**, **Redo** and **History** persist in private project data.
- **2B:** duplicate the selected clip, zoom the time scale up to 16×, switch snapping on/off, and roll a junction by holding and dragging between clips or tapping there and choosing **Roll cut**. A rolling cut moves the boundary without changing total length. Both sides need available footage in the direction you move.
- **2C:** tap **Find** to search this screen or the whole app. Try `cut` or `splti`. Sort by recent use or A–Z. Search results reveal editing controls; choosing an edit in search does not apply it. Projects and clip results open directly. **Clear recent use** is independent of project undo history.
- **Preview** has separate resolution and frame-rate targets, Auto, local thumbnail/audio peak caching, and before/after playback readings. Lower rendering targets alone still require decoding the selected playback source. They do not change the MP4.
- **Stage 3:** choose links or private footage copies when creating a project. **Projects** includes rename, duplicate, close, delete, relink, backup, restore and size-first preview-cache clearing. Edits and history are saved together. Reopen the last project near the last paused position when available.
- **Relink video** updates references to an original in a new location, including uses in undo/redo. A video with different known properties is rejected. Always check the preview: matching properties alone cannot prove file identity.
- **Back up project** starts with edits only. Choose **Include full videos** for an independent media backup and **Include undo and redo** for edit history. Backups are unencrypted; a full backup contains entire files including cut footage. **Restore backup** creates a separate project. Without included media, relink each source.
- **Stage 4:** **Preview → Use low-resolution proxies** makes smaller local videos for playback and trimming, up to 640 × 360 or portrait. **Original** is the default. Pause to play originals and resume later from Preview. Finished proxies can be reused; the current unfinished video restarts. **Projects → Free up space** shows proxy and thumbnail sizes before removal. Normal exports always use full source files. Missing videos need relinking even with cached previews.
- Preview the ordered cuts with play, pause and seeking. By default, the first piece sets the canvas and the others fit inside it.
- **5A:** **Export settings** shows the resolution, frame rate, bitrate, codec, size and duration of each original on the timeline, when known. Adjust the short edge, frame-rate limit and target bitrate, or **Reset to Original → Apply**. **Preview → Proxy settings** has its own controls. Each defaults to Original. Changes last for the open project session; recheck settings if you change the first clip or add files.
- Export a **new MP4** locally in **Movies/FossEdit**; the original is opened read-only. H.264 is the default. H.265 is selectable with compatible clips and devices; sound uses AAC. Check the confirmation for video sample copy or re-encoding when reported by Media3.
- **5B:** start an export, proxy job, private copy, backup or restore, then switch apps when the progress panel says you can. Allow notifications to follow progress, return, or cancel before publishing. With notifications off, use FossEdit to check the result or cancel.
- **5C:** open **Projects → Recovery copies** and choose a source. Protection starts off. You can store the full file or a complete smaller proxy where supported. If a video is missing, first try **Relink video**. Otherwise review and verify the saved copies for this session. Low-resolution export requires confirmation each time. **Check videos** leaves recovery. **Free up space** keeps protected files.
- **6A:** pause on a piece, then tap **Crop and rotate** or search `aspect ratio`. Try cropping from any original edge, rotating by 90°, fitting the picture inside the canvas, or filling the canvas. The aspect ratio and solid background apply to the whole project. Check the draft picture, then **Apply** to save both scopes as one undo step. Differently framed parts of a joined clip keep their edits. **Export settings** shows the edited MP4 dimensions.
- **6B:** **Speed and freeze** changes the piece at the playhead. Choose **0.5×**, **1×** or **2×**; sound follows speed, including pitch. **Freeze frame** inserts a separate silent still for 0.1–30 seconds without consuming moving footage. Adjust it by selecting that piece and reopening the tool. Freezes need the linked source or explicitly verified recovery and are limited to sources up to 2,073,600 pixels (such as 1080p). Trim handles use source time; the playhead and rolling cuts use edited time.
- **6C:** pause on a moving piece and choose **Reverse → Reverse piece**. This reverses both picture and sound. **Play forward** restores the direction. Split longer footage first: each reversed piece can use up to 30 seconds of source video, 1,800 frames and 2,073,600 pixels per frame, with even dimensions. Support depends on phone codecs. Reversing needs an extra full-size encode and can reduce quality. After changing a cut, clearing cache or reopening, tap **Prepare reverse** if shown. [Phone checks](PHONE-ONLY.md#test-stage-6c--reverse).
- **6D:** tap between clips or search `fade`. Choose **Dip to black** or **Dip to white**, set the total duration (0.2–4 seconds) and **Apply**. The picture fades to that colour at the cut and back, leaving audio and length alone. An **!** means a dip was shortened or paused to fit. It returns when both touching pieces have room. Choose **No transition** to remove it. Joining across that cut or separating the clips removes the dip; Undo restores it. [Phone checks](PHONE-ONLY.md#test-stage-6d--transitions).
- **7A:** **Sound effects** opens eleven offline synthetic previews. Tap **Preview**, mark favorites and filter recently previewed sounds. Playback stops when the sheet closes, the app loses focus or headphones disconnect. The effects are short procedural approximations. Adding them to edits, imported audio, mixing, voiceover and manual bleep are still in development.
- Typed named actions shared by the buttons and future integrations; no AI integration now.

**Recovery is not a backup.** Deleting the project, clearing app storage or uninstalling removes these copies. Backups and project duplicates do not inherit recovery files. Pre-rendering needs measurements first. See [SPEC.md](SPEC.md) and [PROGRESS.md](PROGRESS.md).

## Get the APK using only your phone

Follow [PHONE-ONLY.md](PHONE-ONLY.md) for download, installation and separate test checklists. Check [PROGRESS.md](PROGRESS.md) for actual build results. No computer or signing key is needed for installation.

Previously, [stage-1 CI run #3 passed](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293) and the user confirmed the core checks on RMX3834 / Android 15. That result covers stage 1 only.

The manual GitHub Actions workflow uses a standard GitHub-hosted Ubuntu runner and a dedicated test signer. Owner steps: [encrypted key backup and restoration](TEST-SIGNING.md). See the [project compatibility contract](PROJECT-FORMAT.md) before changing storage or signing.

## Important test-build limits

- Android **8+** (API 26); one tested phone does not establish compatibility with every Android version or codec.
- Start with a short, ordinary SDR camera clip, one video track and at most one audio track. HDR/protected/ambiguous multi-track input is rejected rather than silently changed. Other formats depend on this phone's codecs.
- Android can interrupt long jobs. The app also stops background processing after five hours. A force-stop or process kill does not resume work. Reopen FossEdit to check for interruption and cleanup. Check the destination before retrying, as the short final publishing step may already have completed. Stay in FossEdit during actions that do not show the switch-apps message.
- Original keeps the edited canvas and sets no frame cap. Framing and time edits require encoding. Very small crops or unusual dimensions can exceed encoder limits: try a fixed aspect ratio. At 2×, the effective video rate doubles. Try a lower frame-rate limit if needed. Re-encoding uses automatic bitrate unless you set a target. A target is not an exact file size. Only a single unchanged-format cut with no picture or timing edits starting on a verified sync sample is eligible for video copy. A failed hardware video encoder setup can retry in software under the same constraints. Format fallbacks are rejected; temporary output receives track, duration, dimension and selected frame-cap checks, not a full visual or privacy audit.
- Temporary space **and** space for the new MP4 are required. Low-space checks are best-effort; cancellation/error cleanup failures are shown rather than hidden.
- Default metadata removal is **not implemented/verified yet**. Treat test exports as potentially identifying. See [PRIVACY.md](PRIVACY.md).
- The app manifest intentionally has **no Internet permission**, accounts, analytics, ads or API keys. No user video is used in CI. Android 8–9 alone request legacy write permission to save the new local file; newer Android versions do not need it.
- **Only when switching from stage 1:** its old disposable signature may require removing that old app once. **From 2A onward install in place.** Do not uninstall or clear storage if an update fails. Both erase private projects and history. The stable test signer is separate from any future production key.

## Build and check

The test build recipe is [.github/workflows/android-test.yml](.github/workflows/android-test.yml): OpenJDK 17, Gradle 8.13, Android SDK 36 / build tools 35.0.0. See [test signing and encrypted phone backup](TEST-SIGNING.md). It runs:

```text
python3 tools/check_source.py
python3 -m unittest discover -s tools -p 'test_*.py'
gradle --no-daemon --console=plain :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python3 tools/check_apk.py app/build/outputs/apk/debug/app-debug.apk
```

After package validation, only the dedicated signing step receives the two private environment secrets. It re-signs the test APK and verifies the pinned certificate before distribution. The allowlist covers only the signed APK, checksum, source link, license notices and separate test/lint reports. No Gradle build scan, dependency-graph submission, remote build cache or automatic push-triggered workflow is enabled. Gradle is installed by the pinned setup action. A locally built disposable debug APK cannot update the signed test app.

Versions/licenses and official references are in [BUILD-NOTES.md](BUILD-NOTES.md) and [NOTICE.md](NOTICE.md). Actual executed checks, CI links and remaining phone tests belong in `PROGRESS.md`, not assumptions in this README.

## License

Project-authored code/artwork: **GPL-3.0-or-later**, no warranty. You may redistribute and modify it under [LICENSE](LICENSE). AndroidX/Media3/Kotlin dependencies retain their upstream licenses/notices. This license does not take ownership of or automatically relicense your videos/exports. Before the early release, finish the [licensing, privacy and signing gate](stages/10-early-release.md).
