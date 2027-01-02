# FossEdit — phone-only installation and tests

For the full update test, start with [**2A build #1**](https://github.com/Skyspeedy/FossEdit/actions/runs/52791727886/artifacts/18257348488) (version code 20001, ZIP expires January 13, 2027). See [PROGRESS.md](PROGRESS.md) for the latest verified build. The green stage-1 run #3 is the earlier single-video app. Its disposable signature differs from the new stable test signer.

## Latest verified download

[Download 7A build #25](https://github.com/Skyspeedy/FossEdit/actions/runs/53290957097/artifacts/18462268498), version 20025 / 0.7.0.25-debug. This ZIP expires January 16, 2027. Extract it and install FossEdit-7A-test.apk over the current test app. Keep projects and the app installed. The signed build, checksum and package checks passed. Its editor emulator check passed normal portrait and stopped at a small-screen, 200% text picture assertion. That check is being investigated. See the [7A phone checklist](#test-stage-7a--editor-layout-and-sound-previews).

## Install a successful test build

1. Sign in to GitHub in your phone browser. Open the successful **FossEdit test APK** run. If needed, go to [Actions](https://github.com/Skyspeedy/FossEdit/actions) and choose a green run for the reviewed `main` commit. Try the browser’s **Desktop site** option if a control is hidden.
2. Under **Artifacts**, tap the **FossEdit-…-test-…** download for that stage, not the reports. Open the ZIP in Files → Downloads and choose **Extract**. Artifacts expire after 14 days. `SOURCE.txt` identifies the exact source; `SHA256SUMS.txt` is for the extracted APK.
3. Tap the extracted **FossEdit-…-test.apk**. If asked, allow **Install unknown apps → Allow from this source** for the file manager opening this APK. You can turn that permission off afterward. Leave Play Protect on. Installing does not require a signing key, password or computer.
4. **Only for the change from stage 1 #3 to 2A:** Android may refuse the new signature. If you know you still have the old *stage-1* FossEdit (test), uninstall that old test app once, then tap the new APK again. Stage 1 had no projects. **Once you have 2A, install future builds as updates.** If an update fails, stop and report the message. Uninstalling or clearing app storage erases projects, history and file grants.
5. Open **FossEdit (test)**. Look for the stage and build number in the header. Android 15 should not request library-wide storage, microphone or camera access. Android 8–9 alone need the legacy storage permission to export.

## Current editor controls

From 7A onward, Projects is the folder icon at the top. Find is the magnifying glass. **Export** stays in the header. The bottom tray scrolls sideways and contains Split, Trim, Sound effects, Crop and rotate, Speed and freeze, Reverse, Duplicate, Join next, movement, Delete clip, Export settings and Help and privacy when applicable. Undo and Redo are arrows above the clip strip. Preview settings is the sliders icon beside the time counter. **Trim** opens the Start/End brackets in a bottom sheet. Earlier test instructions use these same controls in their previous positions. While typing in Find, the header compacts to leave room for results. Close the keyboard to show the scope/order filters and recent-use clearing again; that strip scrolls sideways.

## Test stage 7A — editor layout and sound previews

Install the newest successful 7A test APK as an update. Keep saved projects and the current app installed. Check the build number against its successful Actions run and the matching download.

1. Open a saved project with an available original and a redo step. Check its title, preview, clip order, Undo, Redo and History. Seek, split, undo, and open Trim to adjust both brackets. Close the sheet, undo and restart. Confirm the original project and its history still open.
2. Keep the preview visible while using the timeline. Scroll the bottom tray to Crop and rotate, Speed and freeze, Reverse, Duplicate, Join next, movement and Delete clip. Test only disposable edits, then undo. Find trim, split, sound and export settings. Opening a search result should reveal the control. Only a subsequent edit should alter the timeline.
3. Rotate the phone and increase Android font size. Check the header, preview, timeline and tray stay usable. Try TalkBack with the labeled icons. If you use an RTL language, check layout direction, scrolling, seeking and the earlier/later controls. Restore your preferred phone settings afterward.
4. Open Sound effects. Preview the offline sounds at a comfortable system media volume. These are synthetic approximations. Mark favorites, switch filters, close and reopen, then restart FossEdit. Favorites and recently previewed sounds should persist. Start a preview, close the sheet or switch apps and confirm it stops. Check headset unplugging and audio interruptions if convenient. Sounds cannot be inserted into the timeline yet.
5. Open Export settings from the tray or Find. Export with the header button. Compare the new MP4 with preview for cuts, picture, sound and sync. Check a second export can be cancelled, existing exports stay intact and original files are unchanged. Keep personal media on the phone.

Record physical-phone results separately from hosted Android 15 emulator checks. Stage 7 insertion, mixing, voiceover, imported audio, manual bleep and noise reduction have separate implementation and test work remaining.

## Test 2A on the RMX3834

Use two short local SDR videos you can edit. Use throwaway copies for the missing-file test. Keep all videos on the phone.

1. **Project:** tap **Projects → New project**, name it, then **Import video**. Tap **Add video** to append another clip. Use **Projects → Save project** to change its name. Each completed edit also saves automatically. Try canceling the file picker.
2. **Cuts:** select the first clip. Drag the **Start** and **End** brackets inward, check the readout and frame preview, then drag back to restore footage. Pause, seek inside a clip, and tap **Split**. Tap the left half, then **Join next**. Try joining two different videos. Join keeps their order; it does not restore deleted gaps.
3. **Order and history:** hold a clip, drag to a new position, then release. Try **Move earlier/later** as well. **Delete clip** removes only a timeline entry. Tap **Undo**, **Redo**, then **Undo** again. Look at **History** and remember the count of redo steps. Use a throwaway project to test changing the limit or clearing history; removed steps cannot be restored.
4. **Restart:** close FossEdit and reopen the named project. Confirm the cut order and redo count. Restart the phone, unlock it and reopen the same project. Check that the original videos play without selecting them again and that **Redo** and **Undo** still work. If comfortable, force-stop after a completed edit and reopen too. Do not clear data.
5. **Export:** seek to the beginning and play across the cuts. Tap **Export a new MP4** and keep FossEdit visible. Open the new file in **Movies/FossEdit**. Compare cut order, duration, picture, orientation, sound and sync with preview. Check that the originals are unchanged. Repeat and tap **Cancel** before **Finishing save**. Check that it does not claim success. The short final save cannot be canceled. Test exports may retain identifying metadata.
6. **Missing file:** in a spare project use a disposable copy on removable storage if available. Close the app, safely disconnect the storage, reopen the project and check that cuts remain and preview/export cannot silently skip the file. Reconnect and tap **Check videos**. For revoked access, tap **Select original** and choose the same document. A moved or replaced file can get a different identifier; general relinking comes later. Skip this test if it would risk an original.
7. **2A update:** leave a redo step in #1. Install [2A build #2](https://github.com/Skyspeedy/FossEdit/actions/runs/52797989613/artifacts/18259279851) directly over it. Check the header shows **20002**, reopen and repeat the redo, restart and export checks. If already on a newer build, test the next update instead of downgrading.

## Test 2B

1. Install [2B build #3](https://github.com/Skyspeedy/FossEdit/actions/runs/52801387248/artifacts/18263015062) over 2A. Check **20003**. Open a project with saved history and check undo/redo. Select a clip, tap **Duplicate**, then trim the copy. Check that the previous clip stays unchanged.
2. Try **+** and **−**. The seek and trim windows show finer time ranges around the playhead and handles. Releasing lets the window follow the new position. Return to 1× for the entire range. Try seeking near a clip boundary with **Snap** on and off.
3. Split a clip, note total time, then hold and drag the **↔** junction. Try tapping it for the slider. The cut point should move, the total should stay fixed and Undo should restore both sides in one step. Full, untrimmed adjacent files can lack spare footage and should show a clear explanation. Holding the body of a clip should reorder it instead.
4. Reopen, play and export. Compare the duplicated section, new cut, sound and duration against preview. Keep originals on the phone.

## Test 2C

1. Install [2C build #4](https://github.com/Skyspeedy/FossEdit/actions/runs/52806027797/artifacts/18262633780) in place. Check **20004**. Reopen a saved project with at least two clips. Tap **Find** → search `cut`, `splti` and `recortar`. Open **Trim** or **Split** from the results. The control should be highlighted without changing the project. Test **Find clips** with a filename and select the result. Keep filenames private.
2. In **Projects**, switch **Last used** to **A–Z**. Compare local results with **Whole app** for `fps`. Choose a setting, then check **Last used** again after closing and opening the app. Test **Clear recent use on this phone**, then verify **History**, **Undo** and **Redo** are intact. Android’s own Files picker controls its own search.
3. With a short video containing sound, pause, wait for a thumbnail and waveform, and seek at least four seconds. The time range should follow the current piece. Trim and undo. Try a silent video and turn the thumbnail switch off and on. The strip should pause analysis during playback.
4. **Compare preview settings:** choose **Preview → Source** for both controls, start a new measurement, play the same 10 seconds and pause. Note first-frame ms, app heap MiB and decoder drops plus played time. Select **360** and **15**, start a new measurement and repeat from the same point. Compare readings; smaller numbers are not guaranteed. Restore both to **Auto**. No need to deliberately heat up the phone.
5. Export in a lower preview setting. Compare the MP4 dimensions, cuts, sound and timing with the source-quality preview. Keep the original. If the phone says it switched to direct playback, note that separately.

## Test stage 3

1. Install [stage 3 build #5](https://github.com/Skyspeedy/FossEdit/actions/runs/52816793222/artifacts/18267149801) over 2C. Check **20005**. Reopen an earlier project, make a small edit and undo once. Close the app, then reopen and try **Redo**. Check **Projects → Save project** can rename it. **Close project** returns to the start screen.
2. Make two throwaway projects with the same short sample video. Leave one linked, and enable **Keep private video copies** in the other before importing. Changing this switch later applies to future imports and relinks. **Duplicate project** with the switch on to copy all current and history sources into a new project.
3. Using only a disposable sample, move it in Files. Reopen both projects. The private copy should play independently. If the linked one needs help, use **Relink video**, choose the missing item, then select the moved file. Try a different-length file first; it should be rejected. Check the correct one in preview, undo, redo and export.
4. Pause to build a thumbnail. Check **Projects → Free up space** shows the amount first. Clean it, then reopen and verify both projects, private footage and history still work. The visible thumbnail can regenerate.
5. **Projects → Back up project**. Start with both boxes off. Choose a new local file in Downloads. **Restore backup** should create a separate project needing relinking; history should be empty. Repeat with **Include full videos** and **Include undo and redo** on. Check the restored project plays independently and the saved redo step works. Keep the unencrypted `.fossedit` files private; full backups can include trimmed-out and deleted footage.
6. Cancel a private copy or backup midway. Verify earlier work still opens. Try restoring an unrelated file; existing projects must stay intact. Delete only a throwaway project and verify its linked original, backup, exports and other projects remain. Keep separate copies of important videos before testing.

## Test stage 4

1. Install [stage 4 build #6](https://github.com/Skyspeedy/FossEdit/actions/runs/52821956874/artifacts/18268694523) over stage 3 and check **20006**. Use a short disposable 720p or 1080p SDR video with sound. Open **Preview** and check **Original** is selected for playback. Check **Export: Original** below the MP4 button. Play a section and note the first-frame time, app heap, played time and drops from **Preview**.
2. Choose **Preview → Use low-resolution proxies**. Keep the editor visible. If time permits, tap **Pause and play original**, then pause playback and choose **Resume proxy creation** in Preview. Completed videos are reused when possible. Cancel a separate attempt; check that originals still play and no new video appeared in Movies.
3. Finish generating proxies. Check the **Proxy preview** dimensions under the player, seek, split, trim and undo. Listen for sync. Play the same section as step 1, compare measurements and note any heat or lag. Actual speed depends on the phone. Smaller sources can stay original. Test **Preview → Original**, then switch back.
4. With the proxy visible, export the same timeline. In Files or Photos check the new MP4 keeps the original canvas size, timing, cut order and sound. The input should be unchanged. Use **Projects → Free up space**, check both amounts before confirming, then reopen the project and try Undo and Redo.
5. With a disposable source only, create a proxy, move that source out of reach in Files and return to FossEdit. If Android loses the link, the app should require relinking before export. Select the same original using **Relink video**, check playback and rebuild the preview. Never rely on proxies as backups.

## Test stage 5A — file details and quality

Build #7 showed a preview error with the End handle in an Android 15 emulator. For #7 switch **Preview → Original** before trimming. For the follow-up build check the same handle with a 360 px, 15 fps proxy active. Confirm the cut, proxy label and Undo.

1. Install [**5A build #8**](https://github.com/Skyspeedy/FossEdit/actions/runs/52834155366/artifacts/18275009248) as an update over stage 4 or 5A #7. Check **20008**. Reopen a saved project and check Undo and Redo. Try a short 720p or 1080p SDR clip with sound. Tap **Export settings** under the export button. Compare each original’s details with Files or Photos. Missing information should show as unknown.
2. Check **Original** and H.264. Note the size estimate. Drag each available slider or tap its **Suggested** value. Notice how the estimate changes. Choose **Apply**. Under **Preview → Proxy settings**, check **Original**, try a smaller size, tap **Make proxies** and play the preview. Recheck your export choices.
3. Keep the editor visible and tap **Export a new MP4**. In Movies/FossEdit check the new file’s size, dimensions and playback, including sound and orientation. A frame cap may produce fewer frames; bitrate and size are estimates. Check **Reset to Original → Apply** independently for export and proxies. A higher setting cannot restore lost detail.
4. Try an unmodified H.264 clip and then trim just its end. Compare the copy or re-encode message and play each file to the end in another player. Trim the start into a moving scene and check that no earlier frames play. Check H.265 only if offered. Use a disposable HDR clip if available: detected HDR should show an explanation. Check cancellation. Verify the original and edit history are intact.

## Test stage 5B — background tasks

**Skip 5B #9:** cancellation can stay on **Stopping safely**. If stuck, use Android Settings → Apps → FossEdit (test) → Force stop. Reopen and check the destination before retrying. Update in place to #10 or later.

1. Install [**5B build #10**](https://github.com/Skyspeedy/FossEdit/actions/runs/52844829166/artifacts/18278304390) as an **update**. Check **20010**. Reopen a saved project. Check Undo and Redo. Use a disposable local SDR clip with sound and tap **Duplicate** a few times so export takes long enough to switch apps.
2. Tap **Export a new MP4**. If Android asks, tap **Allow** for notifications. Wait for **You can switch apps**, press Home, and pull down the notification shade. Check the task and progress. Expand the notification and tap **Cancel**. Return to FossEdit and check for a cancellation message. Look in **Movies → FossEdit** for any unexpected output. Cancellation ends once publishing starts.
3. Start again. Press Home and lock the screen for a while. When finished, tap the notification. Play the whole new MP4. Check the picture, sound, order, length and unchanged original. Try generating a preview proxy in the background too. Notifications should not show file or project names.
4. In Android **Settings → Apps → FossEdit (test) → Notifications**, switch notifications off. Export again. Check for the in-app notice, press Home, return and try **Cancel**. Restore your preferred notification setting.
5. Optional interruption test: during another disposable export, use Android **Settings → Apps → FossEdit (test) → Force stop**. Reopen, check the interruption message, saved edits and Undo. Check the destination before retrying. **Do not clear storage or uninstall.** Android can stop work early, and a force-stopped app cannot send a completion alert.

Record **pass / fail / not tested** for each step and any safe error code. No personal media, filenames, device logs or secrets are needed. Keep each part’s results separate.

## Test stage 5C — recovery copies

1. Install [**5C build #11**](https://github.com/Skyspeedy/FossEdit/actions/runs/52852912061/artifacts/18283771219) as an **update**. Check **20011**. Reopen an existing project and check Undo and Redo. For the remaining steps use a new project linked to a **disposable duplicate** of a short 720p or larger local SDR video with sound. Keep a separate safe original.
2. Trim the end. Tap **Projects → Recovery copies → the video**. Check **Off** and the storage costs. Select **Low resolution → Save recovery copy** if offered. Try Cancel during creation. Retry and wait for the verified size. Reopen and confirm the saved size. A regular export should still use the original resolution.
3. In Files, move only the disposable video. Tap **Check videos**. If Android follows the file, it is still linked; record the missing-file step as untested. Otherwise check **Relink video** is first, use **Projects → Free up space** and verify the protected copy remains. Removing it should be unavailable while the original is missing.
4. If you cannot relink, tap **I cannot relink · Review recovery copies → Verify and use**. Check the low-resolution label. Undo the trim and play through the original end. Try export, cancel at the quality warning and verify no MP4 was created. Retry and confirm. Check picture, duration and audio in the separate MP4.
5. Tap **Check videos → Relink video**, select the old name and choose the moved video in Files. Check the preview, history and normal full-detail export. In Recovery copies cancel the removal prompt, then remove the copy separately. Repeat with **Full quality**: check the saved size, label and new export. A full copy needs as much storage as the entire input.

Uninstalling, clearing app data or deleting the project removes protected copies. Keep independent backups. Record each result separately, including any skipped steps.

## Test stage 6A — framing

**Skip #12–#15**: #12 can shrink rotated previews, #13 can stop preview after a canvas change, #14 can stay on Pause at the end, and #15 can fail to replay after export. Already installed? Keep the app and update in place.

1. Install [**6A build #16**](https://github.com/Skyspeedy/FossEdit/actions/runs/52877795939/artifacts/18294445268) as an **update**. Check **20016**. Open a saved project and try Redo. Use a spare short landscape SDR video with sound and something distinctive on one side for the next steps. With **Rotate right** and the automatic canvas, the picture should use the full preview height.
2. Pause in the middle, tap **Split**, then select the second half. Tap **Find**, type `crop` and choose **Crop and rotate**. Tap **Rotate right**, drag **Crop left** and tap **Cancel**. The picture and history should be unchanged.
3. Repeat the edit. Scroll down, choose **1:1** and **White**, then **Apply**. Play from the beginning. Both halves should have a square canvas; only the second should turn and crop. Check the white space and the paused thumbnails. Try **Fill canvas** on that half. Undo it, close and reopen the app, then Redo. Drag a trim handle on the rotated part and check the picture.
4. Select the first half, tap **Join next**, seek to each side of the cut and check that the two pictures remain different. Try a portrait clip, **Rotate left**, **9:16**, **Fit inside** and a different background. **Reset this piece** and **Reset project canvas** work separately. Check that one Undo reverses everything from one Apply.
5. If available, make a low-resolution preview proxy. Compare playback with **Preview → Original**, including the cut. Let it reach the end: **Play** should return. Check **Export settings** for the original file details and edited MP4 dimensions. Export with **Original**. Tap **Play** in FossEdit to replay from the start. Open the new MP4 in **Movies → FossEdit** and compare framing, colour, timing and sound. Verify the source did not change. Test a smaller export separately.

Record pass, fail or skipped for each step. Include any safe error code or preview lag, keeping filenames and footage private.

## Test stage 6B — speed and freeze

Skip #17: tapping **Apply** in Export settings opened the Android launcher during testing. If already installed, keep your projects and update in place.

1. Install [**6B build #18**](https://github.com/Skyspeedy/FossEdit/actions/runs/52887772880/artifacts/18298054311) as an **update**. Check **20018**. Open an existing project and try Redo. For these checks start a separate project with a short, ordinary SDR video up to 1080p. Visible hand claps or taps you can hear make it easier to check the timing. Note the original length.
2. Pause, tap **Find**, type `speed` and open **Speed**. Try **0.5×**, check the proposed length, then **Cancel**. Nothing should change. Try **Speed and freeze → 2× → Apply**. Eight seconds should now play in four. Movement should speed up and voices should sound higher. Undo to return to normal.
3. Pause near the middle and tap **Split**. Set the first clip to **2×** and the second to **0.5×**. Tap the first clip and play through the change. Listen for each visible tap. Drag a trim handle and Undo. Hold and drag the ↔ junction within the available footage; the total length should stay fixed. Undo again.
4. Select the second clip, open **Speed and freeze → Freeze frame**, check the picture and apply the default two seconds. A separate silent clip should appear and the total should grow by two seconds. Change the still’s duration, Undo, close and reopen FossEdit, then Redo. Check seeking, replay and the next moving frame. Also try freezing near a trimmed end, with a rotated crop and with a video without sound.
5. Export a new MP4, play it in the phone’s video player and compare picture, length, sound pitch, silence and clap timing. Check the original. In **Export settings** choose a lower frame limit. Tap **Apply** near the top and check the new limit on the editor screen. Try **Reset to Original → Apply**. If available, compare proxy playback with Original. Cancel another export and check that no partial movie remains.
6. Compare **Preview → Playback measurements** before and after, and note free space and any heat or stutters. Record pass, fail or skipped; only share timings, numbers and safe error codes. Your videos stay on your phone.

## Test stage 6C — reverse

1. Install the verified [**6C update #21**](https://github.com/Skyspeedy/FossEdit/actions/runs/52905590645/artifacts/18305686637) over your earlier test app. Keep app storage. Check that an existing project opens and Redo still works. Make a separate test project with a short SDR video of movement and a few audible taps. Start with 5–10 seconds at 720p or below. Record its length, free space and **Preview → Playback measurements**.
2. Pause and use **Find** to search `backwards`. Open **Reverse**, check the source times, then **Cancel**. Open **Reverse → Reverse piece**. During preparation try **Cancel** again. Check that playback is still forward. Repeat and let it finish. The last picture should come first, sound should run backwards and the length should stay the same. Seek, play through the end, replay and check the taps against the picture.
3. Try **Undo**, restart FossEdit and **Redo**. Tap **Prepare reverse** whenever it appears. Try **Split**, then **Reverse → Play forward** on just the second piece. Check both sides of the cut. Change speed, crop and add a freeze on the reversed side. Check the picture, silence and return to movement. Try Undo, the trim handles and a rolling cut. On a reversed piece Start is the higher source time.
4. Export to a new MP4 and compare both picture and sound with the editor. If a preview proxy is available, repeat with it turned on. Check the original is unchanged. Open **Projects → Free up space**, check the size for reversed pieces, clear the cache, then prepare again. Confirm history still works. With a disposable copy only, move the original and check that a cached reverse cannot replace it. Relink the source.
5. Compare measurements and free storage before, during and after. If practical, try a silent video, portrait footage and a longer clip up to 30 seconds. A piece over 30 seconds should ask you to split first. Note preparation time, playback lag, dropped frames, heat, any mismatch and the displayed reverse step if an error occurs. Report pass, fail or skipped; keep videos and project files on the phone.

## Test stage 6D — transitions

Skip #22: the long press opened the rolling cut control but dragging failed to shorten the transition in two Android 15 checks. If it is already installed, keep app storage and update in place.

1. Use the verified **6D update** over your earlier test app. Choose **Update** and keep storage. Open a saved project, check Undo and Redo, then use a separate eight-second video with movement and a few audible taps. Note the length, free space and **Preview → Playback measurements**.
2. Pause near the middle, tap **Split** and then tap **↔** between the clips. Try **Dip to white → Cancel**. Playback should still cut straight across. Tap again, choose **Dip to black → 2 s → Apply**, then play. The picture should darken for one second, reach black at the cut, then return over one second. Listen for an uninterrupted soundtrack. The total length should stay the same.
3. Hold and drag the junction to move the cut, or tap the junction and choose **Roll cut**. Move it until one clip has about a second left. Look for **!** and **Shortened**. Move even closer to the end (under 0.2 seconds) and check **Inactive**. Move it back to the middle. The two-second dip should return. Check Undo, Redo and reopening. Hold and drag the clip itself to reorder and check that Undo restores the junction.
4. Try **Find →** search `fade` **→ Dip to white**. Change the duration, apply it and seek through it. Check **No transition → Apply**, then Undo. Try a square canvas with a coloured background, a speed change, a reverse, and dips on both sides of a freeze frame. The picture and background should fade together. Trim and roll previews show the source picture so you can see the frame under the handle.
5. Export a new MP4 and compare both sides of each cut with the preview. Listen for taps lining up and silence during the freeze. Check the original, free space, playback measurements and heat. Note any wrong colour, jump, delay or failure, and whether you used proxies. Report pass, fail or skipped without sending media or projects.

## Owner: building from the phone

- First follow [TEST-SIGNING.md](TEST-SIGNING.md) to make and verify an encrypted off-phone backup of the stable test identity. This is separate from project data. Keep the passphrase private.
- Source, commit metadata, run logs and artifacts are public. Follow the [upload audit](UPLOAD-AUDIT.md) and current approval. Keep personal media, private project data, credentials and signing material out of Git, logs and artifacts.
- After the approved push, sign in to [Skyspeedy/FossEdit](https://github.com/Skyspeedy/FossEdit), open **Actions → FossEdit test APK → Run workflow**, select **main**, tick the confirmation for the test signing/build and artifact storage, and tap **Run workflow**. The manual workflow uses the standard GitHub-hosted Ubuntu runner. No new build is needed to download an existing green artifact.
- If the run fails, report only the step name and safe error text. A failed or skipped signing check is not an installable build. Do not replace the signer to fix a failure.
