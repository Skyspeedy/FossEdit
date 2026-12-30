# FossEdit 2A — phone-only installation and test

For the update test, start with [**2A build #1**](https://github.com/Skyspeedy/FossEdit/actions/runs/52791727886/artifacts/18257348488) (version code 20001, ZIP expires January 13, 2027). See [PROGRESS.md](PROGRESS.md) for the latest **2A** run. The green stage-1 run #3 is the earlier single-video app. Its disposable signature differs from the new stable test signer.

## Install a successful 2A build

1. Sign in to GitHub in your phone browser. Open the successful **Stage 2A test APK** run. If needed, go to [Actions](https://github.com/Skyspeedy/FossEdit/actions) and choose a green run for the reviewed `main` commit. Try the browser’s **Desktop site** option if a control is hidden.
2. Under **Artifacts**, tap **FossEdit-2A-test-…**, not `stage2a-test-reports-…`. Open the ZIP in Files → Downloads and choose **Extract**. Artifacts expire after 14 days. `SOURCE.txt` identifies the exact source; `SHA256SUMS.txt` is for the extracted APK.
3. Tap **FossEdit-2A-test.apk**. If asked, allow **Install unknown apps → Allow from this source** for the file manager opening this APK. You can turn that permission off afterward. Leave Play Protect on. Installing does not require a signing key, password or computer.
4. **Only for the change from stage 1 #3 to 2A:** Android may refuse the new signature. If you know you still have the old *stage-1* FossEdit (test), uninstall that old test app once, then tap the new APK again. Stage 1 had no projects. **Once you have 2A, install future builds as updates.** If an update fails, stop and report the message. Uninstalling or clearing app storage erases projects, history and file grants.
5. Open **FossEdit (test)**. Look for **FossEdit · 2A test**. Android 15 should not request library-wide storage, microphone or camera access. Android 8–9 alone need the legacy storage permission to export.

## Test 2A on the RMX3834

Use two short local SDR videos you can edit. Use throwaway copies for the missing-file test. Keep all videos on the phone.

1. **Project:** tap **Projects → New project**, name it, then **Import video**. Tap **Add video** to append another clip. Use **Projects → Save project** to change its name. Each completed edit also saves automatically. Try canceling the file picker.
2. **Cuts:** select the first clip. Drag the **Start** and **End** brackets inward, check the readout and frame preview, then drag back to restore footage. Pause, seek inside a clip, and tap **Split**. Tap the left half, then **Join next**. Try joining two different videos. Join keeps their order; it does not restore deleted gaps.
3. **Order and history:** hold a clip, drag to a new position, then release. Try **Move earlier/later** as well. **Delete clip** removes only a timeline entry. Tap **Undo**, **Redo**, then **Undo** again. Look at **History** and remember the count of redo steps. Use a throwaway project to test changing the limit or clearing history; removed steps cannot be restored.
4. **Restart:** close FossEdit and reopen the named project. Confirm the cut order and redo count. Restart the phone, unlock it and reopen the same project. Check that the original videos play without selecting them again and that **Redo** and **Undo** still work. If comfortable, force-stop after a completed edit and reopen too. Do not clear data.
5. **Export:** seek to the beginning and play across the cuts. Tap **Export a new MP4** and keep FossEdit visible. Open the new file in **Movies/FossEdit**. Compare cut order, duration, picture, orientation, sound and sync with preview. Check that the originals are unchanged. Repeat and tap **Cancel** before **Finishing save**. Check that it does not claim success. The short final save cannot be canceled. Test exports may retain identifying metadata.
6. **Missing file:** in a spare project use a disposable copy on removable storage if available. Close the app, safely disconnect the storage, reopen the project and check that cuts remain and preview/export cannot silently skip the file. Reconnect and tap **Check videos**. For revoked access, tap **Select original** and choose the same document. A moved or replaced file can get a different identifier; general relinking comes later. Skip this test if it would risk an original.
7. **Future 2A update:** when another signed test build is available, keep a project with a redo step, update over the existing app, reopen and repeat the restart and export checks. Record “not tested” until two compatible versions are available.

Record **pass / fail / not tested** for each step and any safe error code. No personal media, filenames, device logs or secrets are needed. Keep each part’s results separate.

## Owner: building from the phone

- First follow [TEST-SIGNING.md](TEST-SIGNING.md) to make and verify an encrypted off-phone backup of the stable test identity. This is separate from project data. Keep the passphrase private.
- Source, commit metadata, run logs and artifacts are public. Follow the [upload audit](UPLOAD-AUDIT.md) and current approval. Keep personal media, private project data, credentials and signing material out of Git, logs and artifacts.
- After the approved push, sign in to [Skyspeedy/FossEdit](https://github.com/Skyspeedy/FossEdit), open **Actions → Stage 2A test APK → Run workflow**, select **main**, tick the confirmation for the test signing/build and artifact storage, and tap **Run workflow**. The manual workflow uses the standard GitHub-hosted Ubuntu runner. No new build is needed to download an existing green artifact.
- If the run fails, report only the step name and safe error text. A failed or skipped signing check is not an installable build. Do not replace the signer to fix a failure.
