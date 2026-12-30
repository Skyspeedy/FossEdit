# SPDX-License-Identifier: GPL-3.0-or-later
"""Background regression path for the existing manual, disposable Android 15 test only."""
import hashlib
import re
from device_update import DEVICE_MOVIE, PACKAGE, bar_contrast, import_chart, install, locate, read_export, shell, tap


def reopen():
    # An Android dialog can be the only accessible window until the result is dismissed.
    shell('am', 'start', '-W', '-n', PACKAGE + '/org.fossedit.app.MainActivity')


def background_export():
    shell('input', 'keyevent', 'KEYCODE_HOME')
    services = shell('dumpsys', 'activity', 'services', PACKAGE)
    if not re.search(r'isForeground=true foregroundId=10 types=0x0*2000\b', services):
        raise RuntimeError('Expected an active mediaProcessing service after leaving the editor')


def clean_stop():
    if 'isForeground=true' in shell('dumpsys', 'activity', 'services', PACKAGE):
        raise RuntimeError('Service still active after task ended')
    if shell('run-as', PACKAGE, 'ls', '-A', 'cache/stage1-exports'):
        raise RuntimeError('Export left an unfinished scratch file')
    if shell('find', '/sdcard/Movies', '-name', "'*FossEdit-test-*'"):
        raise RuntimeError('Cancelled work left a file in Movies')


def check_background(root, previous, number):
    source = import_chart(root, previous, '1280x720')
    shell('mkdir', '-p', '/sdcard/Movies')
    for i in range(2, 5):
        tap('Duplicate')
        locate(f'Clip {i} of {i}')
    install(root, number)
    locate('Audio peaks near the playhead')
    tap('Export a new MP4')
    tap('Don.t allow')
    locate('You can switch apps. Notifications are off.*')
    locate('Exporting MP4')
    background_export()
    reopen()
    tap('Cancel')
    locate('Cancelled before finishing.*')
    tap('Dismiss')
    locate('Audio peaks near the playhead')
    clean_stop()
    print('PASS: denied notification permission, active service after Home, in-app cancellation and cleanup')

    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    tap('Export a new MP4')
    locate('You can switch apps. Tap the notification.*')
    background_export()
    shell('cmd', 'statusbar', 'expand-notifications')
    locate('FossEdit · MP4 export')
    if not locate('Cancel', timeout=4, required=False):
        tap('Expand|Expand notification|Show more')
    locate('Exporting MP4')
    tap('Cancel')
    shell('cmd', 'statusbar', 'collapse')
    reopen()
    locate('Cancelled before finishing.*')
    tap('Dismiss')
    locate('Audio peaks near the playhead')
    clean_stop()
    print('PASS: notification permission, Home, service progress and notification cancellation')

    tap('Export a new MP4')
    locate('Exporting MP4')
    background_export()
    shell('am', 'force-stop', PACKAGE)
    reopen()
    locate('The last task was interrupted.*')
    tap('Dismiss')
    locate('Clip [1-4] of 4')
    locate('Audio peaks near the playhead')
    clean_stop()
    print('PASS: force-stop reported interruption and reopened project')

    # Android's documented foreground time-limit test override on this throwaway AVD only.
    key = 'media_processing_fgs_timeout_duration'
    old = shell('device_config', 'get', 'activity_manager', key)
    try:
        shell('device_config', 'put', 'activity_manager', key, '4500')
        if shell('device_config', 'get', 'activity_manager', key) != '4500':
            raise RuntimeError('Android did not accept the temporary timeout setting')
        tap('Export a new MP4')
        locate('Exporting MP4')
        background_export()
        shell('cmd', 'statusbar', 'expand-notifications')
        locate('Task interrupted or failed.*', timeout=50)
        shell('cmd', 'statusbar', 'collapse')
        reopen()
        locate('Background time ran out.*')
        tap('Dismiss')
        clean_stop()
        print('PASS: Android media-processing timeout stopped the job and reported failure')
    finally:
        if old.isdecimal():
            shell('device_config', 'put', 'activity_manager', key, old)
        else:
            shell('device_config', 'delete', 'activity_manager', key)

    locate('Audio peaks near the playhead')
    for i in (3, 2):
        tap('Undo')
        locate(f'Clip [1-4] of {i}')
    locate('Audio peaks near the playhead')
    tap('Export a new MP4')
    locate('Exporting MP4')
    background_export()
    shell('cmd', 'statusbar', 'expand-notifications')
    tap('Finished. Tap to return to FossEdit.*', timeout=180)
    frames, size, duration = read_export(root, set(), False, started=True)
    if len(frames) != 384 or size != (1280, 720) or abs(duration - 16) > 0.25:
        raise RuntimeError('Background MP4 is missing original content')
    if min(bar_contrast(root / 'output-1.mp4', t) for t in (2, 10)) < 100:
        raise RuntimeError('Background MP4 lost original detail')
    if 'isForeground=true' in shell('dumpsys', 'activity', 'services', PACKAGE):
        raise RuntimeError('Service still active after publication')
    if shell('sha256sum', DEVICE_MOVIE).split()[0] != hashlib.sha256(source.read_bytes()).hexdigest():
        raise RuntimeError('Background work changed source bytes')
    print('PASS: completed in background, notified, reopened after completion, one decodable 16 s MP4, original intact')
