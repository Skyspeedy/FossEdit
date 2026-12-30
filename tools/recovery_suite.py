# SPDX-License-Identifier: GPL-3.0-or-later
"""Check session-only recovery on the existing synthetic disposable Android 15 emulator."""
import hashlib
import re
import subprocess as sp
from device_update import (DEVICE_MOVIE, PACKAGE, adb, append_long_chart, boot, import_chart, install,
                           launch, locate, project_action, read_export, select_file, shell, tap, video_frames)


def protection(name):
    project_action('Recovery copies')
    tap(name)


def check_links():
    if not tap('Check videos', timeout=4, required=False):
        shell('input', 'swipe', 1035, 2180, 1035, 1220, 320)
        tap('Check videos')


def disabled(label):
    rows = locate(label, snapshot=True)
    if not any(n.get('enabled') == 'false' and any(t.get('text') == label for t in n.iter('node')) for n in rows):
        raise RuntimeError('Expected disabled control: ' + label)


def start_copy(quality):
    locate('Off · No extra storage')
    disabled('Save recovery copy')
    locate('Exact copy of the whole original. File size: [0-9].*')
    if quality == 'Low resolution':
        locate('Complete 640 × 360 proxy. Estimated storage: [0-9].*')
    tap(quality)
    tap('Save recovery copy')


def save_copy(quality):
    start_copy(quality)
    locate('Recovery copy verified and saved. Storage used: [0-9].*', timeout=180)
    tap('Dismiss')
    locate('Audio peaks near the playhead')


def cancel_creation(root, source):
    extension, dest = append_long_chart(root, source)
    locate('Clip 2 of 2')
    protection('LongChart.*')
    start_copy('Low resolution')
    locate('Preparing a full-length recovery proxy')
    tap('Cancel')
    locate('Cancelled before finishing.*')
    tap('Dismiss')
    locate('Audio peaks near the playhead')
    if (shell('run-as', PACKAGE, 'find', 'no_backup', '-type', 'f', '-path', "'*/project-media/*'") or
            shell('run-as', PACKAGE, 'find', 'cache', '-name', "'*.part.mp4'") or
            'isForeground=true' in shell('dumpsys', 'activity', 'services', PACKAGE)):
        raise RuntimeError('Cancelled protection left a file or active service')
    if shell('sha256sum', dest).split()[0] != hashlib.sha256(extension.read_bytes()).hexdigest():
        raise RuntimeError('Cancelled protection changed the longer source')
    tap('Undo')
    locate('Clip 1 of 1')
    print('PASS: cancelled recovery generation, released service, no protected or partial file, intact source and Undo')


def private_copy():
    # Inspect only the synthetic fixture, returning no device filenames, footage or hashes to logs.
    names = shell('run-as', PACKAGE, 'find', 'no_backup/project-media', '-type', 'f').splitlines()
    if len(names) != 1 or not re.fullmatch(r'no_backup/project-media/[a-f0-9-]{36}/[a-f0-9-]{36}', names[0]):
        raise RuntimeError('Expected exactly one protected file outside the cache')
    try:
        digest = shell('run-as', PACKAGE, 'sha256sum', names[0]).split()[0]
    except (sp.SubprocessError, IndexError):
        raise RuntimeError('Could not check the protected file') from None
    if not re.fullmatch('[a-f0-9]{64}', digest):
        raise RuntimeError('Bad recovery checksum result')
    return digest


def choose_copy(low):
    rows = locate('I cannot relink · Review recovery copies', snapshot=True)
    text = [n.get('text') for n in rows]
    if 'Relink video' not in text or text.index('Relink video') >= text.index('I cannot relink · Review recovery copies'):
        raise RuntimeError('Expected original relink before recovery')
    if any(n.get('clickable') == 'true' and n.get('enabled') == 'true' and any(
            t.get('text') == 'Export a new MP4' for t in n.iter('node')) for n in rows):
        raise RuntimeError('Missing media allowed export before verification')
    tap('I cannot relink · Review recovery copies')
    locate(r'Use recovery copies\?')
    locate('Low resolution recovery .*640 × 360' if low else 'Full quality recovery .*1280 × 720')
    tap('Verify and use')
    locate('Using low-resolution recovery .*' if low else 'Using full-quality recovery .*')
    locate('Audio peaks near the playhead')


def check_recovery(root, previous, number):
    source = import_chart(root, previous, '1280x720')
    original = hashlib.sha256(source.read_bytes()).hexdigest()
    frames = video_frames(source)
    if len(frames) != 192:
        raise RuntimeError('Expected 192 source frames')
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    locate('Audio peaks near the playhead')
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    cancel_creation(root, source)
    locate('Audio peaks near the playhead')
    tap('End of FossEditChart.*')
    locate(r'0:0[34]\.\d{3}')
    protection('FossEditChart.*')
    print('PASS: restored Redo through update and trimmed linked video before protection')
    save_copy('Low resolution')
    low = private_copy()
    if original == low:
        raise RuntimeError('Low copy was not a proxy')
    adb('reboot')
    adb('wait-for-disconnect')
    boot()
    launch(number)
    locate('Audio peaks near the playhead')
    known = set()
    cut, size, seconds = read_export(root, known, True)
    if size != (1280, 720) or not 3.7 < seconds < 4.3 or not 90 <= len(cut) <= 104 or cut != frames[:len(cut)]:
        raise RuntimeError('Normal export did not retain the original prefix')
    print('PASS: upgrade and Redo, estimated and actual cost, protected low copy, reboot and original trim export')

    held = '/data/local/tmp/ProtectedChart.mp4'
    shell('mv', DEVICE_MOVIE, held)
    check_links()
    locate('Linked video unavailable')
    protection('FossEditChart.*')
    locate('Saved: Low resolution .*')
    locate('A matching original is required.*')
    disabled('Remove recovery copy')
    tap('Close')
    project_action('Free up space')
    locate('Thumbnails and peaks: .*Preview proxies: .*?[1-9].*')
    tap('Free up space', bottom=True)
    locate('Removed .* of rebuildable preview data.*')
    tap('Dismiss')
    if low != private_copy():
        raise RuntimeError('Protected file changed during cache cleanup')
    choose_copy(True)
    print('PASS: protection survived cache clearing with removal disabled, relink was offered first, recovery preview ready')
    tap('Undo')
    locate(r'0:08\.000')
    locate('Audio peaks near the playhead')
    tap('Export settings')
    locate('Recovery file 1 of 1')
    tap('Close')
    tap('Export a new MP4')
    locate(r'Export from low-resolution recovery\?')
    tap('Cancel')
    locate('Audio peaks near the playhead')
    if set(shell('ls', '/sdcard/Movies/FossEdit').splitlines()) != known:
        raise RuntimeError('Cancelling the warning created output')
    print('PASS: recovered trimmed tail, labeled settings and cancelled low-resolution export warning')
    tap('Export a new MP4')
    tap('Export with less detail')
    small, size, seconds = read_export(root, known, True, started=True)
    if size != (640, 360) or not 7.85 < seconds < 8.15 or len(small) != len(frames):
        raise RuntimeError('Expected full duration and all frames from low-resolution recovery')
    print('PASS: required a new warning, exported a complete 360p recovery video with AAC')

    check_links()
    locate('Linked video unavailable')
    moved = '/sdcard/Download/RelinkedChart.mp4'
    shell('mv', held, moved)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + moved)
    tap('Relink video')
    tap('FossEditChart.*')
    locate('This video has a recovery copy.*')
    tap('Relink video', bottom=True)
    select_file(r'RelinkedChart(?:\.mp4)?')
    locate('Audio peaks near the playhead')
    tap('Redo')
    locate(r'0:0[34]\.\d{3}')
    tap('Undo')
    locate(r'0:08\.000')
    protection('RelinkedChart.*')
    tap('Remove recovery copy')
    locate('Turn off recovery for .*')
    tap('Cancel')
    if low != private_copy():
        raise RuntimeError('Cancelling removal lost protection')
    tap('Remove recovery copy')
    tap('Remove recovery copy', bottom=True)
    locate('Recovery is off for this video.*')
    tap('Dismiss')
    if shell('run-as', PACKAGE, 'find', 'no_backup/project-media', '-type', 'f'):
        raise RuntimeError('Confirmed removal left the protected file')
    protection('RelinkedChart.*')
    save_copy('Full quality')
    if private_copy() != original:
        raise RuntimeError('Full-quality protection did not preserve the entire source')
    print('PASS: relink retained Redo and protection; cancelled and confirmed removals; full-quality bytes verified')
    shell('mv', moved, held)
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    locate('Linked video unavailable')
    choose_copy(False)
    full, size, seconds = read_export(root, known, True)
    if size != (1280, 720) or not 7.85 < seconds < 8.15 or full != frames:
        raise RuntimeError('Expected original frames from the full-quality recovery file')
    if shell('sha256sum', held).split()[0] != original:
        raise RuntimeError('Original bytes changed')
    print('PASS: full-quality recovery after process restart, exact original frames, decodable AAC, separate MP4s, intact source')
