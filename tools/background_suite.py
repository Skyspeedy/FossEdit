# SPDX-License-Identifier: GPL-3.0-or-later
"""Background regression path for the existing manual, disposable Android 15 test only."""
import hashlib
import re
from device_update import (DEVICE_MOVIE, PACKAGE, adb, bar_contrast, import_chart, install, invoke, locate,
                           read_export, select_file, shell, tap)


def reopen():
    # An Android dialog can be the only accessible window until the result is dismissed.
    shell('am', 'start', '-W', '-n', PACKAGE + '/org.fossedit.app.MainActivity')


def background_export():
    shell('input', 'keyevent', 'KEYCODE_HOME')
    services = shell('dumpsys', 'activity', 'services', PACKAGE)
    if not re.search(r'isForeground=true foregroundId=10 types=0x0*2000\b', services):
        raise RuntimeError('Expected an active mediaProcessing service after leaving the editor')


def check_notification():
    # Android's package-filtered, redacted dump. Read only numeric progress fields on our ongoing ID.
    dump = shell('dumpsys', 'notification', '--package', PACKAGE)
    for record in dump.split('NotificationRecord(')[1:]:
        header = record.splitlines()[0]
        if 'pkg=' + PACKAGE + ' ' not in header or ' id=10 ' not in header:
            continue
        maximum = 'android.progressMax=Integer (100)' in record
        value = re.search(r'android.progress=Integer \((\d{1,3})\)', record)
        indeterminate = 'android.progressIndeterminate=Boolean (true)' in record
        if maximum and (indeterminate or (value and int(value[1]) <= 100)) and 'actions={' in record:
            print('PASS: active MP4 progress notification with action; indeterminate:', indeterminate)
            return
    raise RuntimeError('Android did not report an MP4 progress notification with an action')


def export_card(rows):
    # The compact Android 15 template can hide the step text when it displays a progress bar.
    # Restrict shade taps to that card. The Android notification record must also show real progress.
    compact = None
    for parent in reversed(rows):
        if parent.get('resource-id', '').endswith((':id/notification_stack_scroller', ':id/notification_panel')):
            continue
        nodes = list(parent.iter('node'))
        titles = [n.get('text') for n in nodes if n.get('resource-id') == 'android:id/title' or
                  n.get('text') == 'FossEdit · MP4 export']
        if titles != ['FossEdit · MP4 export']:
            continue
        bar = any(n.get('resource-id') == 'android:id/progress' and n.get('class') == 'android.widget.ProgressBar'
                  for n in nodes)
        step = any(n.get('text') == 'Exporting MP4' for n in nodes)
        cancel = next((n for n in nodes if n.get('text', '').lower() == 'cancel'), None)
        expand = next((n for n in nodes if n.get('resource-id', '').endswith(':id/expand_button') or
                       re.fullmatch('Expand|Expand notification|Show more', n.get('content-desc', ''), re.I)), None)
        if cancel is not None:
            return cancel, expand, bar, step
        if expand is not None and compact is None:
            compact = None, expand, bar, step
    if compact is not None:
        return compact
    print('Shade node matches:', {label: sum(1 for n in rows if match(n)) for label, match in [
        ('title', lambda n: n.get('text') == 'FossEdit · MP4 export'),
        ('bar', lambda n: n.get('class') == 'android.widget.ProgressBar'),
        ('progress', lambda n: n.get('resource-id') == 'android:id/progress'),
        ('step', lambda n: n.get('text') == 'Exporting MP4'),
        ('expand', lambda n: 'expand' in n.get('resource-id', '').lower()),
        ('cancel', lambda n: n.get('text', '').lower() == 'cancel'),
        ('failure', lambda n: n.get('text', '').startswith('Task interrupted or failed')),
    ]})
    raise RuntimeError('Expected export notification with Android progress and an action')


def tap_node(node):
    left, top, right, bottom = map(int, re.findall(r'-?\d+', node.get('bounds', '')))
    if left >= right or top >= bottom or node.get('enabled') == 'false':
        raise RuntimeError('Notification action is not available')
    shell('input', 'tap', (left + right) // 2, (top + bottom) // 2)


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
    tap('Duplicate')
    locate('Clip 2 of 2')
    # Give Android time to expose the ongoing controls between progress updates, even on fast hosts.
    # The last two clips are undone before the decodable 16-second completion test.
    extension = root / 'LongChart.mp4'
    invoke('ffmpeg', '-v', 'error', '-stream_loop', '19', '-i', source, '-t', '160', '-c', 'copy',
           '-movflags', '+faststart', extension)
    dest = '/sdcard/Download/' + extension.name
    adb('push', extension, '/data/local/tmp/' + extension.name)
    shell('cp', '/data/local/tmp/' + extension.name, dest)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + dest)
    tap('Add video')
    select_file(r'LongChart(?:\.mp4)?')
    locate('Clip 3 of 3')
    tap('Duplicate')
    locate('Clip 4 of 4')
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
    locate('Exporting MP4')
    background_export()
    check_notification()
    shell('cmd', 'statusbar', 'expand-notifications')
    # Use the very snapshot that contains the title. A later dump may miss Android's one-second
    # idle window as the live notification updates, or arrive after the current task has ended.
    cancel, expand, bar, step = export_card(locate('FossEdit · MP4 export', snapshot=True))
    if cancel is None:
        tap_node(expand)
        cancel, _, bar, step = export_card(locate('Cancel', snapshot=True))
    if cancel is None:
        raise RuntimeError('Missing Cancel on the expanded MP4 progress card')
    print('Export notification progress bar:', bar, 'step text:', step)
    tap_node(cancel)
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
    if shell('sha256sum', dest).split()[0] != hashlib.sha256(extension.read_bytes()).hexdigest():
        raise RuntimeError('Background work changed the longer source')
    print('PASS: completed in background, notified, reopened after completion, one decodable 16 s MP4, original intact')
