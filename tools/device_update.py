#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""One disposable Actions emulator. No signing, personal input media or artifact uploads."""
from pathlib import Path
import hashlib
import json
import os
import re
import subprocess as sp
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

from sign_test_apk import PIN, check_certificate

BUILDS = [
    (1, '2A', 52791727886, '11e64199a7b539df18b8ef9201eebe3d0c70ba6e6968278a2b462ffc3114ee59'),
    (2, '2A', 52797989613, '43940a2aa27d3304b4d735f9f44d464523d2b6e12a355ff39eec55573f8ddc7b'),
    (3, '2B', 52801387248, 'f3bd79b38a16152f6d5026cc78da4aed507c5f70a3aec2a8521725bf4d83fc70'),
    (4, '2C', 52806027797, 'ab6f8f77e5d02cdea251cedde8f0081920c9e70a2604647e480a5c55a2b1a400'),
    (5, '3', 52816793222, 'f0b3a395828e6c90763d3088467364a50fbc60df8de6469dd7851ca4eae153ec'),
    (6, '4', 52821956874, '0434586720675eaaee9ffb1fe4ace7b9e28bf4f7f6ed7a03731800b892af4b5d'),
    (7, '5A', 52829391638, '7b0de2e22106e1810e0afea5d9e5013b275db38d3ef5103d9919d14f8f50cc7d'),
    (8, '5A', 52834155366, '26280a614f47f3b9b62e61124ff985c327f9521bbbddf0da451d0ba8e1046172'),
    (9, '5B', 52840531171, '099727aa060c0be10923ef02c21e5442d7d5afe4d86df0bb10b0d0b8c70681db'),
    (10, '5B', 52844829166, '1563cddf747ec2164df9d19fc30c58491a08e0d8d4c24dfdfd491bdf73596e66'),
    (11, '5C', 52852912061, 'bb558eb3438a32c42f8637ec906d1f4df1c62f5d7b05f696ae0cf4b557568e34'),
    (12, '6A', 52862334344, '5f0e2da3ef22467c393cc6fa0b7233896a08e9d4c145b7ac707ca7240742b155'),
    (13, '6A', 52866435520, 'dbb712e9b3e4509b2d6d8ff3aa0970d39f6b3492a92a8e31152ab6abd218939f'),
    (14, '6A', 52869208896, '81e5fac57f6feab602f0f19f37738f40f7e20c2b74af4f4e8fc67620fdde5cb7'),
    (15, '6A', 52873776142, '38c3fe301f474cd227d8ef4396a38231d2b982e8079e88bdd0b7c23cbab769ac'),
    (16, '6A', 52877795939, 'e9f94476cb39100b201d473ecdad8bfd8891322c9e41d06c3683469eee5c5b99'),
    (17, '6B', 52880686083, '5c800225ae735d385296ec49929a9aa5d0ce644c54d2ba295861ca4e4ffe1948'),
    (18, '6B', 52887772880, '85c0541af55b614c845da7ecb36daa5512cdd4b1782c9621f9f61b7a9d4f9ff4'),
    (19, '6C', 52897099729, '76fcbb610d41e4e34981b32bf7bbe43f92cb8a794bd607cee39cc0779c7bf741'),
    (21, '6C', 52905590645, '2313f9d93d0c5ee9dffa482a97a2275f75046fd3c421bfa8be0aa3bf692ebd0c'),
    (22, '6D', 52912158589, '8a2952bdbb62f229d921229c8f5dbc8e57773674a5177aa3390a7fb11cc3ac61'),
    (23, '6D', 52938900889, '7d90d0aeb720744998e7e1ede5c79de67fa07015dadd99523f854e77ecdb10bb'),
    (24, '7A', 53288184091, '8ead8c982f645b2de0490652fee963a27b54763990eb7477cfd5618ae554cde9'),
    (25, '7A', 53290957097, '29e6021f20f140588388b9fd8bdadb127033d3f1ce16a5def991173d36cf2a85'),
]
PACKAGE = 'org.fossedit.app.debug'
REPO = 'Skyspeedy/FossEdit'
SERIAL = 'emulator-5554'
MOVIE = 'FossEditChart.mp4'
DEVICE_MOVIE = '/sdcard/Download/' + MOVIE


def invoke(*args, timeout=60):
    return sp.run([str(x) for x in args], check=True, capture_output=True, text=True,
                  timeout=timeout).stdout.strip()


def download(root, sdk, builds):
    for number, stage, run, expected in builds:
        directory = root / str(number)
        invoke('gh', 'run', 'download', run, '--repo', REPO, '--name', f'FossEdit-{stage}-test-{number}',
               '--dir', directory, timeout=120)
        apk = directory / f'FossEdit-{stage}-test.apk'
        if hashlib.sha256(apk.read_bytes()).hexdigest() != expected:
            raise ValueError('Unexpected test APK')
        certs = invoke(sdk / 'build-tools/35.0.0/apksigner', 'verify', '--print-certs', apk)
        check_certificate(certs, PIN.read_text().strip())
        apk.replace(root / f'{number}.apk')
        print(f'PASS: verified pinned APK #{number} and signer')


def adb(*args, timeout=60):
    try:
        return invoke('adb', '-s', SERIAL, *args, timeout=timeout)
    except sp.CalledProcessError as error:
        # Classify command failures without emitting file names or any captured device contents.
        for cause in ['Permission denied', 'No such file', 'No space left', 'Read-only file system',
                      'device offline', 'device not found', 'INSTALL_FAILED', 'not mounted', 'closed']:
            if cause.lower() in (error.stdout + error.stderr).lower():
                print('ADB error category:', cause)
        raise


def shell(*args):
    return adb('shell', *args)


def boot():
    adb('wait-for-device', timeout=120)
    adb('shell', 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 1; done', timeout=240)
    if shell('getprop', 'ro.build.version.sdk') != '35' or not any(
            shell('getprop', name) == '1' for name in ['ro.boot.qemu', 'ro.kernel.qemu']):
        raise RuntimeError('Only the disposable Android 15 emulator may be used')
    shell('input', 'keyevent', 'KEYCODE_WAKEUP')
    shell('wm', 'dismiss-keyguard')
    # UI Automator loses its active window when Android turns the test display off between taps.
    shell('settings', 'put', 'system', 'screen_off_timeout', '1800000')
    for setting in ['animator_duration_scale', 'transition_animation_scale', 'window_animation_scale']:
        shell('settings', 'put', 'global', setting, '0')
    shell('wm', 'size', '1080x2400')
    shell('wm', 'density', '280')


def ui():
    # Keep XML on the disposable device/in memory only. Never log screen contents or project records.
    path = '/data/local/tmp/fossedit-ui.xml'
    if 'dumped to' not in shell('uiautomator', 'dump', path).lower():
        return []
    tree = ET.fromstring(adb('exec-out', 'cat', path))
    return list(tree.iter('node'))


def editor_focused():
    # On API 35 the focus line is part of the display state. The windows-only dump can omit it.
    focus = [line for line in shell('dumpsys', 'window').splitlines() if 'mCurrentFocus=' in line]
    return len(focus) == 1 and bool(re.search(r'\bu0 ' + re.escape(PACKAGE) + r'[/}]', focus[0]))


def failure_category():
    # Disposable, synthetic emulator only. Do not forward logs, exception messages, paths or UI values.
    if shell('getprop', 'ro.build.version.sdk') != '35' or not any(
            shell('getprop', name) == '1' for name in ['ro.boot.qemu', 'ro.kernel.qemu']):
        return
    try:
        alive = bool(shell('pidof', PACKAGE))
    except sp.CalledProcessError:
        alive = False
    print('FossEdit process still present:', alive)
    print('Emulator awake:', 'mWakefulness=Awake' in shell('dumpsys', 'power'))
    print('Editor window focused:', editor_focused())
    events = shell('logcat', '-b', 'main', '-d', '-t', '400', 'ExoPlayerImplInternal:E', 'MediaCodec:E', '*:S')
    for kind in ['Playback error', 'Renderer error', 'Source error', 'DecoderInitializationException',
                 'VideoFrameProcessingException', 'IllegalClippingException', 'CodecException', 'OutOfMemoryError',
                 'ClassCastException', 'GlException', 'NoSuchElementException', 'IllegalStateException']:
        if kind in events:
            print('Decoder category:', kind)
    for name in ['GlUtil', 'GlProgram', 'FrameProgram', 'FinalShaderProgramWrapper', 'DefaultVideoFrameProcessor',
                 'FramedRenderers', 'BaseGlShaderProgram', 'PlaybackVideoGraphWrapper', 'PieceRenderer',
                 'ImageRenderer', 'ExternallyLoadedImageDecoder', 'StillFrames', 'MediaCodecAudioRenderer', 'DefaultAudioSink']:
        lines = re.findall(r'\(' + name + r'\.(?:kt|java):(\d{1,5})\)', events)
        if lines:
            print('Source location:', name, [int(i) for i in lines[:4]])
    reasons = shell('dumpsys', 'activity', 'exit-info', PACKAGE)
    codes = re.findall(r'\breason=(\d{1,3})\b', reasons)
    if codes:
        print('Recent Android exit reason numbers:', [int(i) for i in codes[:3]])
    crash = shell('logcat', '-b', 'crash', '-d', '-t', '180')
    for error in ['NullPointerException', 'IndexOutOfBoundsException', 'IllegalArgumentException',
                  'IllegalStateException', 'NoSuchMethodError', 'OutOfMemoryError', 'NoClassDefFoundError',
                  'SecurityException', 'RuntimeException', 'StackOverflowError', 'ClassCastException',
                  'ConcurrentModificationException', 'Fatal signal', 'TimeoutException']:
        if error in crash:
            print('Emulator crash category:', error)
    for name in ['EditorViewModel', 'MediaPlan', 'PreviewEngine', 'PreviewPanel', 'EditorScreen', 'MainActivity',
                 'OutputDialog', 'OutputSettings', 'ProxyBuilder', 'Proxies', 'Preview', 'Timeline', 'TaskService',
                 'EditorSession', 'Mp4Exporter', 'VideoInspector', 'OutputProbe', 'PlayerView', 'ExoPlayerImpl',
                 'RecoveryPanel', 'Recovery', 'RecoveryTransfers', 'ProjectStore', 'ProjectLibrary', 'ProjectMedia',
                 'FramingDialog', 'FramingEffect', 'FramedRenderers', 'Framing', 'PieceRenderer',
                 'Timing', 'TimingDialog', 'StillFrames', 'ImageRenderer', 'MediaCodecAudioRenderer', 'DefaultAudioSink',
                 'ReverseBuilder', 'ReverseCodec', 'ReverseOrder', 'ReverseAudio', 'PlaneCopy', 'ReverseCache',
                 'TransitionDialog', 'Transitions', 'TimelinePanel', 'TimelineTools', 'Find', 'FrameProgram']:
        lines = re.findall(r'\(' + name + r'\.(?:kt|java):(\d{1,5})\)', crash)
        if lines:
            print('Source location:', name, [int(i) for i in lines[:4]])


def locate(pattern, *, tap=False, timeout=32, required=True, bottom=False, checkable=False, snapshot=False):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        rows = ui()
        for node in sorted(rows, key=lambda n: int(re.findall(r'-?\d+', n.get('bounds', '[0,0]'))[1]),
                           reverse=True) if bottom else rows:
            if checkable and node.get('checkable') != 'true':
                continue
            if tap and node.get('enabled') == 'false':
                continue
            if not any(re.fullmatch(pattern, node.get(attr, ''), re.I) for attr in ('text', 'content-desc')):
                continue
            bounds = [int(n) for n in re.findall(r'-?\d+', node.get('bounds', ''))]
            if len(bounds) != 4 or bounds[3] <= bounds[1] or bounds[2] <= bounds[0]:
                continue
            if tap:
                x, y = (bounds[0] + bounds[2]) // 2, (bounds[1] + bounds[3]) // 2
                shell('input', 'tap', x, y)
            return rows if snapshot else True
        if any(n.get('text') == 'Could not complete this action' for n in rows):
            for node in rows:
                code = re.fullmatch(r'Preview player code: ([0-9]{1,6})', node.get('text', ''))
                if code:
                    print('Preview player error code:', code.group(1))
                code = re.match(r'This phone could not export this video without a format fallback '
                                r'\(Media3 code ([0-9]{1,6}|fallback)\)\.', node.get('text', ''))
                if code:
                    print('Error category: encoder code', code.group(1))
                step = re.fullmatch(r'Reverse step: (index|pcm|aac|aac-input|aac-output|picture|encoder|decoder|window|yuv-out|yuv-in|avc|mux|finish|stall)',
                                    node.get('text', ''))
                if step:
                    print('Error category: reverse step', step.group(1))
            for reason in ['Could not make this backup', 'Could not restore this backup', 'The selected video',
                           'This file does not match', 'Could not copy', 'The cache size changed', 'Not enough local storage',
                           'Preview stopped', 'This phone could not export', 'The temporary MP4', 'Could not save the change',
                           'Could not create a smaller preview', 'The original changed', 'The preview copy is unavailable',
                           'The preview copies do not fit', 'These settings are unavailable', 'Could not read all the original',
                           'Could not start background work', 'The last task was interrupted', 'Background time ran out',
                           'Could not verify a complete recovery copy', 'A matching original is required',
                           'The available videos changed', 'Review the current recovery files', 'Recovery was turned off',
                           'That edit is outside', 'The action failed safely', 'The new MP4 could not be saved',
                           'This phone could not reverse', 'A source or reverse file changed', 'Reversed pieces exceed',
                           'The reversed picture or sound could not be verified']:
                if any(n.get('text', '').startswith(reason) for n in rows):
                    print('Error category:', reason)
            raise RuntimeError('FossEdit displayed an error during ' + pattern)
    if required:
        markers = {'Import video', 'Projects', 'Play', 'Recent', 'Downloads', 'Open', 'Close', 'Find',
                   'Undo', 'Redo', 'Duplicate', 'Start', 'End', 'Preview', 'History', 'Check videos',
                   'Audio peaks unavailable', 'No audio track', 'Export a new MP4', 'Dismiss', 'Select original',
                   'Relink video', 'Restore backup', 'Back up project', 'Include full videos', 'Include undo and redo',
                   'Free up space', 'Linked video unavailable', 'Save', 'SAVE', 'Cancel', 'Duplicate project', 'Original',
                   'Use low-resolution proxies', 'Pause proxy creation', 'Resume proxy creation', 'Pause',
                   'Proxy settings', 'Export settings', 'Make proxies', 'Reset to Original', 'Apply', 'H.264',
                   'Suggested: 360 px', 'Suggested: 15 fps', 'Suggested: 1000 kb/s', 'Making a smaller preview video',
                   'Checking the preview copy', 'Checking original video bytes', 'Checking linked videos', 'Exporting MP4',
                   'Checking MP4', 'Saving new file', 'Stopping safely', 'Finishing save', 'Allow', 'Wait',
                   'FossEdit · MP4 export', 'Finished. Tap to return to FossEdit.', 'Expand', 'Collapse',
                   'Task interrupted or failed. Open FossEdit to check.', 'Cancelled before finishing.',
                   'Recovery copies', 'Low resolution', 'Full quality', 'Save recovery copy', 'Remove recovery copy',
                   'I cannot relink · Review recovery copies', 'Verify and use', 'Export with less detail',
                   'Verifying video contents', 'Preparing a full-length recovery proxy', 'Crop and rotate', 'Crop edges',
                   'Rotate left', 'Rotate right', 'Fit inside', 'Fill canvas', 'Project aspect ratio', '1:1',
                   'White', 'Reset this piece', 'Reset project canvas', 'Split', 'Join next', 'Speed and freeze',
                   'Speed', 'Freeze frame', '0.5×', '1×', '2×', 'Suggested: 30 fps', 'Reading the frame…',
                   'Reverse', 'Reversed', 'Reverse piece', 'Play forward', 'Prepare reverse', 'Reversing video',
                   'Reversing sound', 'Checking reverse files and sources', 'Transition', 'No transition',
                   'Dip to black', 'Dip to white', '2 s', '4 s', 'Snap', 'Cyan', 'Roll cut 1 / 2'}
        print('Number of UI nodes:', len(rows))
        print('Visible test controls:', sorted({node.get('text') for node in rows} & markers))
        if os.getenv('FOSSEDIT_SUITE') == 'transitions':
            for node in rows:
                if node.get('package') != PACKAGE:
                    continue
                text = node.get('text', '')
                for label, regex in [('playhead ms', r'0:(\d\d)\.(\d{3}) / 0:\d\d\.\d{3}'),
                                     ('roll ms', r'Roll cut 1 / 2 · 0:(\d\d)\.(\d{3})'),
                                     ('move', r'Move clip ([12]) to position ([12])'),
                                     ('history', r'Applied: ([0-5]) · Redo: ([0-5]) · Limit: 50'),
                                     ('selection', r'Clip ([1-3]) of ([1-3])'),
                                     ('dip ms', r'[12] / [23] · Dip to (?:white|black) · (?:Shortened to )?0:0([0-4])\.(\d00).*'),
                                     ('inactive', r'[12] / [23] · Dip to (?:white|black) · Inactive · .*')]:
                    match = re.fullmatch(regex, text)
                    if match:
                        values = [int(v) for v in match.groups()]
                        print('Test layout:', label, values[0] * 1000 + values[1] if label.endswith('ms') else values)
        if os.getenv('FOSSEDIT_SUITE') == 'editor':
            for node in rows:
                if node.get('package') != PACKAGE:
                    continue
                text, description = node.get('text', ''), node.get('content-desc', '')
                kind = text if text in {'Trim', 'Start', 'End', 'Close', 'Clip 1 of 1', 'All sounds',
                                        'Censor beep', 'Favorites', 'Recent', 'Split', 'Export'} else None
                if description.startswith('Start of '): kind = 'start slider'
                if description.startswith('End of '): kind = 'end slider'
                if kind:
                    print('Editor diagnostic:', kind, re.findall(r'-?\d+', node.get('bounds', '')),
                          node.get('class', '').rsplit('.', 1)[-1], node.get('scrollable'))
            keyboard = shell('dumpsys', 'input_method')
            print('Editor diagnostic: keyboard shown:', bool(re.search(r'mInputShown=true|isInputViewShown=true', keyboard)))
        if rows:
            category = {PACKAGE: 'editor', 'com.android.launcher3': 'launcher', 'com.android.systemui': 'system UI',
                        'com.android.permissioncontroller': 'permission', 'android': 'system dialog'}
            print('Test layout: active window category:', category.get(rows[0].get('package'), 'other'))
        raise RuntimeError('Expected UI control did not appear: ' + pattern)
    return False


def tap(pattern, **kwargs):
    return locate(pattern, tap=True, **kwargs)


def launch(number):
    shell('am', 'start', '-W', '-n', PACKAGE + '/org.fossedit.app.MainActivity')
    locate('FossEdit .*' + (str(20000 + number) if number > 1 else '2A test'))


def install(root, number):
    if 'Success' not in adb('install', '-r', root / f'{number}.apk', timeout=120):
        raise RuntimeError('In-place installation failed')
    launch(number)
    print(f'PASS: installed and opened #{number} (version {20000 + number})')


def select_file(name):
    if not tap(name, timeout=10, required=False):
        tap('Show roots|Show navigation drawer|Open navigation drawer')
        tap('Downloads')
        tap(name)


def generate_chart(source, size):
    chart = f'testsrc2=size={size}:rate=24'
    if size == '1280x720':
        # One-pixel alternating vertical bars vanish on a 2:1 downscale, even if later upscaled.
        chart += '[base];color=black:size=256x160:rate=24,drawgrid=w=2:h=160:t=1:c=white[bars];[base][bars]overlay=32:32'
    invoke('ffmpeg', '-loglevel', 'error', '-f', 'lavfi', '-i', chart,
           '-f', 'lavfi', '-i', 'anullsrc=r=44100:cl=stereo', '-t', '8', '-threads', '2', '-c:v', 'libx264',
           '-preset', 'ultrafast', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-movflags', '+faststart', source)


def bar_contrast(file, seconds):
    patch = sp.check_output(['ffmpeg', '-v', 'error', '-ss', str(seconds), '-i', file, '-vf',
                             'crop=128:64:64:64,format=gray', '-frames:v', '1', '-threads', '1', '-f', 'rawvideo', '-'])
    if len(patch) != 128 * 64:
        raise RuntimeError('Could not decode chart detail')
    return abs(sum(patch[::2]) - sum(patch[1::2])) * 2 / len(patch)


def import_chart(root, number, size='640x360', *, generate=generate_chart):
    source = root / MOVIE
    generate(source, size)
    install(root, number)
    # The launcher can be ready before shared storage is mounted on the first boot.
    adb('shell', 'until [ -d /sdcard/Android ]; do sleep 1; done', timeout=90)
    shell('mkdir', '-p', '/sdcard/Download')
    adb('push', source, '/data/local/tmp/' + MOVIE)
    shell('cp', '/data/local/tmp/' + MOVIE, DEVICE_MOVIE)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + DEVICE_MOVIE)
    tap('Import video')
    select_file(r'FossEditChart(?:\.mp4)?')
    locate('Clip 1 of 1')
    return source


def append_long_chart(root, source):
    # Give cancellation checks enough time even on a fast emulator host.
    extension = root / 'LongChart.mp4'
    invoke('ffmpeg', '-v', 'error', '-stream_loop', '19', '-i', source, '-t', '160', '-c', 'copy',
           '-movflags', '+faststart', extension)
    dest = '/sdcard/Download/' + extension.name
    adb('push', extension, '/data/local/tmp/' + extension.name)
    shell('cp', '/data/local/tmp/' + extension.name, dest)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + dest)
    tap('Add video')
    select_file(r'LongChart(?:\.mp4)?')
    return extension, dest


def check_updates(root):
    source = import_chart(root, 1)
    tap('Undo')
    locate('Add a video to the timeline')
    print('PASS: imported synthetic SDR footage through the system picker and saved a redo branch')
    install(root, 2)
    tap('FossEditChart.*')
    locate('Add a video to the timeline')
    tap('Redo')
    locate('Clip 1 of 1')
    tap('History')
    locate('Applied: 1 .*Redo: 0 .*')
    tap('Close')
    print('PASS: project and Redo survived the 2A update')
    adb('reboot')
    adb('wait-for-disconnect')
    boot()
    launch(2)
    tap('FossEditChart.*')
    locate('Play')
    locate('Clip 1 of 1')
    print('PASS: reopened linked timeline after emulator reboot without reselecting the video')
    install(root, 3)
    tap('FossEditChart.*')
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    print('PASS: project opened in 2B; duplicate and undo succeeded')
    install(root, 4)
    tap('Projects')
    tap('FossEditChart.*')
    locate('Clip 1 of 1')
    tap('Redo')
    locate('Clip 2 of 2')
    locate('Audio peaks near the playhead')
    tap('Find')
    tap('Search here')
    shell('input', 'text', 'splti')
    tap('Split')
    locate('Clip 2 of 2')
    print('PASS: 2C restored the duplicate, generated audio peaks and found Split without applying it')
    check_export(root, source, DEVICE_MOVIE)


def check_export(root, source, original, size='640x360'):
    tap('Export a new MP4')
    locate('Saved .* in Movies/FossEdit\\.', timeout=120)
    outputs = shell('ls', '/sdcard/Movies/FossEdit').splitlines()
    if len(outputs) != 1 or not re.fullmatch(r'FossEdit-test-[0-9-]+[a-f0-9]{12}\.mp4', outputs[0]):
        raise RuntimeError('Expected exactly one separate MP4')
    exported = root / 'result.mp4'
    adb('pull', '/sdcard/Movies/FossEdit/' + outputs[0], exported)
    duration = float(invoke('ffprobe', '-v', 'error', '-show_entries', 'format=duration',
                            '-of', 'default=noprint_wrappers=1:nokey=1', exported))
    if abs(duration - 16) > 0.25:
        raise RuntimeError('Export does not contain both copies')
    dimensions = invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height',
                        '-of', 'csv=s=x:p=0', exported)
    if dimensions != size:
        raise RuntimeError('Unexpected exported dimensions')
    if size == '1280x720':
        if min(bar_contrast(exported, t) for t in (2, 10)) < 100:
            raise RuntimeError('Export lost the original one-pixel chart detail')
        print('PASS: full-resolution one-pixel detail survived in both exported clips')
    invoke('ffmpeg', '-v', 'error', '-xerror', '-i', exported, '-map', '0:v:0', '-map', '0:a:0', '-f', 'null', '-')
    print('PASS: separate 16-second export has decodable video and audio at', size)
    if shell('sha256sum', original).split()[0] != hashlib.sha256(source.read_bytes()).hexdigest():
        raise RuntimeError('Input file changed')
    print('PASS: original synthetic file bytes unchanged')


def project_action(title):
    tap('Projects')
    tap(title)


def restore_backup():
    project_action('Restore backup')
    tap('Restore backup', bottom=True)
    select_file(r'FossEdit-\d+(?:\.fossedit)?(?:\.bin)?')
    locate('Restored as a separate project.*')
    tap('Dismiss')


def check_storage(root, number):
    source = import_chart(root, 4)
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    project_action('FossEditChart.*')
    locate('Clip 1 of 1')
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    # A fresh process must resume the saved v3 project with its redo branch.
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    locate('Clip 1 of 1')
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    print('PASS: migrated 2C project and resumed after force-stop with Redo')
    project_action('Back up project')
    tap('Include full videos', checkable=True)
    tap('Include undo and redo', checkable=True)
    locate('History can include deleted clips.*')
    tap('Back up project', bottom=True)
    tap('Save')
    locate('Project backup saved.*')
    tap('Dismiss')
    print('PASS: wrote a full local backup through the Android document picker')
    moved = '/sdcard/Download/Relocated.mp4'
    shell('mv', DEVICE_MOVIE, moved)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + moved)
    restore_backup()
    locate('Clip 1 of 1')
    locate('Audio peaks near the playhead')
    project_action('Free up space')
    locate('Rebuildable cache: .*')
    tap('Free up space', bottom=True)
    locate('Removed .* of rebuildable preview data\\.')
    tap('Dismiss')
    tap('Redo')
    locate('Clip 2 of 2')
    print('PASS: restored private footage and saved history survived cache clearing with the source moved')
    check_export(root, source, moved)
    tap('Dismiss')
    project_action('Delete project')
    tap('Delete project', bottom=True)
    locate('Import video')
    project_action('FossEditChart.*')
    # Some document IDs survive a same-volume rename; both cases still allow explicit relinking.
    if not tap('Relink video', timeout=6, required=False):
        project_action('Relink video')
    tap('FossEditChart.*')
    tap('Relink video', bottom=True)
    select_file(r'Relocated(?:\.mp4)?')
    locate('Clip 1 of 1')
    tap('Redo')
    locate('Clip 2 of 2')
    locate('Audio peaks near the playhead')
    if shell('sha256sum', moved).split()[0] != hashlib.sha256(source.read_bytes()).hexdigest():
        raise RuntimeError('Source changed after relink')
    print('PASS: deleted only the restored project, relinked the original project and redid the duplicate')


def check_proxies(root, number):
    source = import_chart(root, 5, '1280x720')
    if bar_contrast(source, 2) < 200:
        raise RuntimeError('Invalid source chart')
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    locate('Clip 1 of 1')
    locate('Audio peaks near the playhead')
    tap('Preview')
    locate('Original')
    tap('Use low-resolution proxies')
    active = 'Proxy preview · 640 × 360'
    locate(active, timeout=150)
    locate('Audio peaks near the playhead')
    tap('Play')
    locate(r'Pause|0:0[1-8]\.\d{3} / 0:08\.\d{3}')
    tap('Pause', timeout=4, required=False)
    locate('Play')
    tap('Redo')
    locate('Clip 2 of 2')
    locate(active)
    print('PASS: 720p project resumed with Redo, generated and played the 360p preview')
    tap('Preview')
    tap('Original')
    locate('Audio peaks near the playhead')
    if locate(active, timeout=2, required=False):
        raise RuntimeError('Preview selection did not reset')
    tap('Preview')
    tap('Use low-resolution proxies')
    locate(active, timeout=150)
    locate('Audio peaks near the playhead')
    check_export(root, source, DEVICE_MOVIE, '1280x720')
    tap('Dismiss')
    locate(active)
    # Move the generated chart outside the document provider while a proxy exists.
    retained = '/data/local/tmp/RetainedChart.mp4'
    shell('mv', DEVICE_MOVIE, retained)
    if not tap('Check videos', timeout=5, required=False):
        shell('input', 'swipe', 1010, 2060, 1010, 900, 350)
        tap('Check videos')
    locate('The preview copy is unavailable.*|Linked video unavailable')
    if any(n.get('text', '').startswith('The preview copy is unavailable') for n in ui()):
        tap('Dismiss')
    locate('Linked video unavailable')
    locate('Relink video')
    buttons = [n for n in ui() if n.get('clickable') == 'true' and any(
        t.get('text') == 'Export a new MP4' for t in n.iter('node'))]
    if any(n.get('enabled') == 'true' for n in buttons):
        raise RuntimeError('Export unexpectedly available with missing original')
    print('PASS: a cached preview did not hide a missing original')
    project_action('Free up space')
    locate('Thumbnails and peaks: .*Preview proxies: .*?[1-9].*')
    tap('Free up space', bottom=True)
    locate('Removed .* of rebuildable preview data\\.')
    tap('Dismiss')
    moved = '/sdcard/Download/RestoredChart.mp4'
    shell('mv', retained, moved)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + moved)
    tap('Relink video')
    tap('FossEditChart.*')
    tap('Relink video', bottom=True)
    select_file(r'RestoredChart(?:\.mp4)?')
    locate('Audio peaks near the playhead')
    tap('Undo')
    locate('Clip 1 of 1')
    if shell('sha256sum', moved).split()[0] != hashlib.sha256(source.read_bytes()).hexdigest():
        raise RuntimeError('Chart bytes changed')
    print('PASS: cleared cache, relinked original and undid duplicate without losing footage')


def video_frames(path):
    # Decode without applying MP4 edit lists: a hidden tail must not pass as a real trim.
    hashes = invoke('ffmpeg', '-v', 'error', '-xerror', '-ignore_editlist', '1', '-i', path, '-map', '0:v:0',
                    '-threads', '1', '-f', 'framemd5', '-')
    return [line.split(',')[-1].strip() for line in hashes.splitlines() if line and not line.startswith('#')]


def export_summary(pattern):
    # Wrapped labels can push the summary below the fold. Restore the scroll position after reading it.
    if not locate(pattern, timeout=4, required=False):
        shell('input', 'swipe', 1035, 2190, 1035, 1500, 350)
        locate(pattern)
        shell('input', 'swipe', 1035, 1000, 1035, 2250, 320)


def read_export(root, known, copied, codec='h264', *, started=False, audio=True):
    if not started:
        tap('Export a new MP4')
    locate(r'Saved .* in Movies/FossEdit\.', timeout=150)
    locate(r'Video copied without re-encoding\.' if copied else r'Video re-encoded\.')
    names = set(shell('ls', '/sdcard/Movies/FossEdit').splitlines())
    if len(names - known) != 1 or not known.issubset(names):
        raise RuntimeError('Expected one new output and all previous exports')
    name = (names - known).pop()
    if not re.fullmatch(r'FossEdit-test-[0-9-]+[a-f0-9]{12}\.mp4', name):
        raise RuntimeError('Unexpected output name')
    known.add(name)
    path = root / f'output-{len(known)}.mp4'
    adb('pull', '/sdcard/Movies/FossEdit/' + name, path)
    tracks = json.loads(invoke('ffprobe', '-v', 'error', '-show_entries',
                               'stream=codec_name,codec_type,width,height,duration', '-of', 'json', path))['streams']
    if sorted(t['codec_name'] for t in tracks) != (['aac', codec] if audio else [codec]):
        raise RuntimeError('Unexpected codecs or missing track')
    video = next(t for t in tracks if t['codec_type'] == 'video')
    if audio:
        invoke('ffmpeg', '-v', 'error', '-xerror', '-i', path, '-map', '0:a:0', '-f', 'null', '-')
    tap('Dismiss')
    return video_frames(path), (video['width'], video['height']), float(video['duration'])


def tagged_chart(path):
    # The chart tests rejection of a PQ signal tag only, not color accuracy or an HDR display.
    invoke('ffmpeg', '-loglevel', 'error', '-f', 'lavfi', '-i',
           'testsrc2=size=640x360:rate=24,setparams=color_primaries=bt2020:color_trc=smpte2084:colorspace=bt2020nc',
           '-t', '1', '-threads', '1', '-c:v', 'libx264', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p',
           '-x264-params', 'colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc', path)
    if invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=color_transfer',
              '-of', 'default=noprint_wrappers=1:nokey=1', path) != 'smpte2084':
        raise RuntimeError('Generated chart lacks the test color tag')


def check_quality(root, number):
    source = import_chart(root, 6, '1280x720')
    frames = video_frames(source)
    if len(frames) != 192:
        raise RuntimeError('Invalid generated 24 fps chart')
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    locate('Audio peaks near the playhead')
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    tap('Export settings')
    locate('Original file 1 of 1')
    locate(r'(?s)1280 × 720 · 24\.00 fps · H\.264.*Bitrate: [^U].*Size: [^U].*Length: 0:08\.000')
    locate(r'Original · H\.264')
    locate(r'Estimated MP4 size: [0-9].*')
    tap('Close')
    print('PASS: restored history, original 720p24 details and default export settings')

    tap('Preview')
    tap('Proxy settings')
    locate('Resolution · short edge: Original')
    tap('Suggested: 360 px')
    tap('Suggested: 15 fps')
    tap('Suggested: 1000 kb/s')
    locate('Estimated proxy storage: [0-9].*')
    print('PASS: selected custom proxy settings and displayed storage estimate')
    tap('Make proxies')
    locate('Making a smaller preview video|Checking the preview copy|Proxy preview · 640 × 360', timeout=50)
    print('PASS: observed proxy processing or completed preview')
    locate('Proxy preview · 640 × 360', timeout=150)
    locate('Audio peaks near the playhead')
    export_summary(r'Export: Original · H\.264 .*')
    print('PASS: custom 360p, 15 fps, 1000 kb/s preview created; export remains Original')

    tap('End of FossEditChart.*')  # Middle of the end-handle range, about four seconds.
    locate(r'0:0[34]\.\d{3}')
    locate('Audio peaks near the playhead')
    locate('Proxy preview · 640 × 360')
    print('PASS: end trim retained the capped preview')
    known = set()
    cut, size, seconds = read_export(root, known, True)
    if (size != (1280, 720) or not 3.7 < seconds < 4.3 or not 90 <= len(cut) <= 104 or
            cut != frames[:len(cut)]):
        raise RuntimeError('Copied trim is not the expected visible prefix without edit lists')
    print('PASS: copied trim kept pixel-identical original frames without the cut tail, plus decodable AAC')
    tap('Undo')
    locate(r'0:08\.000')
    tap('Export settings')
    tap('Suggested: 360 px')
    tap('Suggested: 15 fps')
    tap('Suggested: [0-9]+ kb/s')
    locate('Frame rate limit: 15 fps')
    tap('Apply')
    export_summary(r'Export: H\.264 · Short edge: 360 px · Frame cap: 15 fps · Bitrate: [0-9]+ kb/s .*')
    encoded, size, seconds = read_export(root, known, False)
    if size != (640, 360) or not 7.85 < seconds < 8.15 or not 119 <= len(encoded) <= 121:
        raise RuntimeError('Selected export dimensions, duration or frame limit not met')
    tap('Export settings')
    locate('Resolution · short edge: 360 px')
    tap('Reset to Original')
    locate(r'Original · H\.264')
    tap('Apply')
    locate('Proxy preview · 640 × 360')
    export_summary(r'Export: Original · H\.264 .*')
    print('PASS: 360p 15 fps export from the restored cut and independent reset')
    tap('Export settings')
    tap('Suggested: 360 px')
    if any(n.get('clickable') == 'true' and n.get('enabled') == 'true' and
           any(t.get('text') == 'H.265' for t in n.iter('node')) for n in ui()):
        tap(r'H\.265')
        locate(r'H\.265 · Short edge: 360 px .*')
        tap('Apply')
        export_summary(r'Export: H\.265 · Short edge: 360 px .*')
        hevc, size, seconds = read_export(root, known, False, 'hevc')
        if size != (640, 360) or not 7.85 < seconds < 8.15 or len(hevc) != 192:
            raise RuntimeError('Unexpected H.265 result')
        print('PASS: H.265 offered at 360p and verified with all 192 video frames and AAC')
    else:
        tap('Close')
        print('SKIP: H.265 not available at 360p in this emulator')
    tap('Preview')
    tap('Original')
    locate('Audio peaks near the playhead')
    tagged = root / 'PQChart.mp4'
    tagged_chart(tagged)
    dest = '/sdcard/Download/' + tagged.name
    adb('push', tagged, '/data/local/tmp/' + tagged.name)
    shell('cp', '/data/local/tmp/' + tagged.name, dest)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + dest)
    tap('Add video')
    select_file(r'PQChart(?:\.mp4)?')
    locate('HDR video detected.*')
    tap('Dismiss')
    locate('Clip 1 of 1')
    if shell('sha256sum', DEVICE_MOVIE).split()[0] != hashlib.sha256(source.read_bytes()).hexdigest():
        raise RuntimeError('Source bytes changed')
    print('PASS: rejected synthetic PQ tag, preserved timeline and original bytes')


def main():
    if (os.getenv('GITHUB_ACTIONS'), os.getenv('GITHUB_REPOSITORY'), os.getenv('GITHUB_REF'),
            os.getenv('GITHUB_EVENT_NAME')) != ('true', REPO, 'refs/heads/main', 'workflow_dispatch'):
        sys.exit('Only for manual owner-branch Actions checks')
    root = Path(os.environ['RUNNER_TEMP']) / 'fossedit-update'
    sdk = Path(os.environ['ANDROID_HOME'])
    suite = os.environ['FOSSEDIT_SUITE']
    # Build #20 produced no APK. Select by run number, never by position in the pin list.
    numbers = {'timeline': (1, 2, 3, 4), 'storage': (4, 5), 'proxies': (5, 6), 'quality': (6, 8),
               'background': (8, 10), 'recovery': (10, 11), 'framing': (11, 16),
               'timing': (16, 18), 'reverse': (18, 21), 'transitions': (21, 23), 'editor': (23, 25)}[suite]
    builds = [build for build in BUILDS if build[0] in numbers]
    if tuple(build[0] for build in builds) != numbers:
        sys.exit('Test build pair not yet pinned')
    if sys.argv[1:] == ['download']:
        root.mkdir()
        download(root, sdk, builds)
    elif sys.argv[1:] == ['test']:
        os.environ['PATH'] = str(sdk / 'platform-tools') + os.pathsep + os.environ['PATH']
        os.environ['ANDROID_AVD_HOME'] = str(root.parent / 'fossedit-avd')
        binary = sdk / 'emulator/emulator'
        if 'fossedit' not in invoke(binary, '-list-avds').splitlines():
            sys.exit('Android emulator could not locate the generated AVD')
        if invoke('adb', 'devices').splitlines()[1:]:
            sys.exit('Expected a fresh runner with no connected devices')
        args = [binary, '-avd', 'fossedit', '-port', '5554', '-no-window', '-no-audio', '-no-boot-anim',
                '-no-snapshot', '-gpu', 'swiftshader', '-feature', '-Vulkan', '-cores', '2', '-memory', '2048',
                '-no-metrics', '-partition-size', '2048']
        diagnostics = tempfile.TemporaryFile()
        emulator = sp.Popen(args, stdout=diagnostics, stderr=sp.STDOUT)
        try:
            try:
                boot()
            except Exception:
                # This stream contains only emulator startup diagnostics, before any APK or media is installed.
                diagnostics.seek(0)
                for line in diagnostics.read().decode(errors='replace').splitlines():
                    if re.search(r'ERROR|PANIC|FATAL|failed|unknown option|not found|not enough|cannot|invalid', line, re.I):
                        print('Startup:', re.sub(r'(?:/[^ ]+|[A-Za-z0-9_-]{36,})', '[redacted]', line)[:200])
                raise
            if suite == 'timeline':
                check_updates(root)
            elif suite == 'storage':
                check_storage(root, builds[-1][0])
            elif suite == 'proxies':
                check_proxies(root, builds[-1][0])
            elif suite == 'background':
                from background_suite import check_background
                check_background(root, builds[0][0], builds[-1][0])
            elif suite == 'recovery':
                from recovery_suite import check_recovery
                check_recovery(root, builds[0][0], builds[-1][0])
            elif suite == 'framing':
                from framing_suite import check_framing
                check_framing(root, builds[0][0], builds[-1][0])
            elif suite == 'timing':
                from timing_suite import check_timing
                check_timing(root, builds[0][0], builds[-1][0])
            elif suite == 'reverse':
                from reverse_suite import check_reverse
                check_reverse(root, builds[0][0], builds[-1][0])
            elif suite == 'transitions':
                from transition_suite import check_transitions
                check_transitions(root, builds[0][0], builds[-1][0])
            elif suite == 'editor':
                from editor_suite import check_editor
                check_editor(root, builds[0][0], builds[-1][0])
            else:
                check_quality(root, builds[-1][0])
        except RuntimeError:
            try:
                failure_category()
            except (sp.SubprocessError, OSError):
                print('Emulator diagnostics unavailable')
            raise
        finally:
            emulator.terminate()
            try:
                emulator.wait(timeout=15)
            except sp.TimeoutExpired:
                emulator.kill()
            diagnostics.close()
    else:
        sys.exit('Expected download or test')


if __name__ == '__main__':
    main()
