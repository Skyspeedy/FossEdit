# Get and install FossEdit using only your Android phone

**Stage 1 APK #3 passed CI and the user reported that the core checks passed on RMX3834 / Android 15.** See [PROGRESS.md](PROGRESS.md) for the remaining checks. Never send your videos, passwords, tokens or signing keys to GitHub or to a chat.

## Download the already-built test APK

1. Sign in to GitHub in your phone browser and open [FossEdit-stage1-debug-3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293/artifacts/18246110937). This downloads a ZIP, not a directly installable APK.
2. If that link does not start a download, open [successful build #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52761860293), scroll to **Artifacts**, and tap **FossEdit-stage1-debug-3**. Do not choose `stage1-test-reports-3`. Try the browser's **Desktop site** option if GitHub hides the controls.
3. In your file manager, open the ZIP and choose **Extract**. Tap **FossEdit-stage1-debug.apk**, then follow section 4 below. You do **not** need to run another build first.

The ZIP is about **14.2 MB** and expires **2027-01-13 13:43 UTC**. The APK checksum, exact source commit, passed checks and remaining warnings/untested cases are in [PROGRESS.md](PROGRESS.md). It is debug-signed; no key or password is needed to install it.

## 1. Source upload approval comes first

The requested target is a **new public `FossEdit` repository** under the authenticated GitHub account, using **only standard GitHub-hosted runners**. Before creating/pushing it, the assistant must:

1. Check the exact source file list for secrets and personal data.
2. Show the target and what will be uploaded. Public code/docs and build logs/artifacts will be visible to others; deleting them later cannot recall copies.
3. Ask for the owner's final upload approval. Earlier approval to prepare code/CI is not this final approval.

Only source, documentation, licenses and workflow/scripts belong in that upload. No videos or private signing material. Do not create the repository with a conflicting existing project or overwrite existing work. Use the account's approved GitHub no-reply email for commits, not a private email.

## 2. Start a new build in your phone browser (optional; not needed for APK #3)

After the approved source upload:

1. Open [github.com/Skyspeedy/FossEdit](https://github.com/Skyspeedy/FossEdit) in your browser and sign in to GitHub. The public repository was created after the explicit post-audit approval; use `PROGRESS.md` for actual build/run results.
2. Tap **Actions**. If tabs are hidden, scroll the repository tab bar sideways or use the browser's **Desktop site** option.
3. Tap **Stage 1 APK** → **Run workflow**.
4. Select the `main` branch. Tick the confirmation approving this source-only build and debug-APK/test-report storage, then tap **Run workflow**.
5. Open the new run. Wait for a **green check**. Standard GitHub-hosted public-repository builds are normally available without a paid runner; check your account's current Actions policy/limits. No self-hosted or larger paid runner is configured.

If the run fails, do **not** install an APK from an unrelated or failed run. Share the failed step name and redacted error text, not a video or credentials. Test reports can help diagnose it. A successful build is not yet a phone test.

## 3. Download and extract

1. At the bottom of the successful run, find **Artifacts**.
2. Tap **FossEdit-stage1-debug-…**, not `stage1-test-reports-…`. You must be signed in to download artifacts.
3. Open the downloaded ZIP with your phone's file manager and choose **Extract**. The APK is **FossEdit-stage1-debug.apk**. A ZIP itself is not installable.
4. The folder also contains a checksum, license notices and `SOURCE.txt`, which points to the exact source commit. Artifacts expire after **14 days**; rerun the workflow if needed.

## 4. Install on the RMX3834 / Android 15

1. Tap the extracted APK.
2. If Android blocks it, allow **Install unknown apps / Allow from this source** for the browser or file manager opening the APK. Wording varies by Realme software version. You can switch that permission off again afterward.
3. Install and open **FossEdit (test)**. It needs no account, Internet or key. On Android 15 it should not request storage-library, microphone or camera permissions; import uses Android's picker for one file.
4. If Android says the signature conflicts with an older test, uninstall **only the old FossEdit (test)** and retry. Do not uninstall unrelated apps or disable Play Protect globally. Do not ignore a warning about an APK from an unknown source/repository.

## 5. Stage-1 phone test — keep everything on-device

Use a short SDR camera clip you are permitted to edit, downloaded locally. There is no need to upload it.

- Open **Import video** and choose the clip. Try canceling the picker too.
- Play, pause and seek. Check portrait/landscape orientation and audible A/V sync.
- Tap **Export a new MP4** and keep FossEdit visible until it says saved.
- Open your phone's **Movies/FossEdit** folder (some file managers show it under Internal storage). Play the **new** `FossEdit-test-….mp4` in a video player. Compare length, orientation, visible content and A/V sync with preview; confirm your original still exists unchanged.
- Try another export and tap **Cancel**. It must not report success or leave an ordinary completed export. If cleanup fails, the app should warn you.
- Try leaving the editor during an export: stage 1 should stop unfinished cancellable work and explain the interruption, not promise background encoding. The short **Finishing save** step cannot be canceled and may complete if already started; in that case it must truthfully report the saved file. Reopen and retry.
- Test a bad/unsupported file and low-storage behavior only if safe. Do not fill your phone deliberately or delete originals for a test. Note any cases you could not test.
- Try larger system text/screen-reader labels and rotating the phone. Do not claim success for untested cases.

Tell the assistant which checks passed/failed and any safe numeric error code. Do not send passwords, tokens, private paths or your videos. **Stop at stage 1**: the next stage needs your phone-test result and separate approval.
