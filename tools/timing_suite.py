# SPDX-License-Identifier: GPL-3.0-or-later
"""Synthetic flash/click alignment checks. No recorded footage, sound or test outputs are uploaded."""
import array
import hashlib
import json
import os
import re
import struct
import subprocess as sp
import time
from device_update import (DEVICE_MOVIE, PACKAGE, REPO, SERIAL, editor_focused, export_summary, import_chart,
                           install, invoke, launch, locate, read_export, shell, tap)
from framing_suite import rgb_frame


def generate(source, size):
    assert size == '640x360'
    # At 24 fps each three-frame flash starts on a half-second. A 40 ms test click starts with it.
    picture = ("color=blue:size=640x360:rate=24,drawbox=c=yellow:t=fill:enable='gte(t,4)',"
               "drawbox=x=240:y=120:w=160:h=120:c=red:t=fill:enable='between(n,96,97)',"
               "drawbox=c=white:t=fill:enable='between(mod(n,24),12,14)'")
    audio = "aevalsrc='if(between(mod(t,1),0.5,0.54),0.5*sin(2*PI*900*t),0)':s=48000"
    invoke('ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', picture, '-f', 'lavfi', '-i', audio,
           '-t', '8', '-threads', '2', '-c:v', 'libx264', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p',
           '-g', '24', '-c:a', 'aac', '-movflags', '+faststart', source)


def decoded(path, *args):
    return sp.run(['ffmpeg', '-v', 'error', '-xerror', '-i', path, *args, '-'], capture_output=True,
                  check=True, timeout=60).stdout


def sync(path, first, last, hold=0):
    duration = 4 / first + hold + 4 / last
    expected = [(i + .5) / first for i in range(4)] + [4 / first + hold + (i + .5) / last for i in range(4)]
    times = json.loads(invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
                              'frame=best_effort_timestamp_time', '-of', 'json', path))['frames']
    rgb = decoded(path, '-map', '0:v:0', '-vf', 'scale=16:16:flags=area,format=rgb24', '-fps_mode', 'passthrough',
                  '-threads', '1', '-f', 'rawvideo')
    if len(times) * 768 != len(rgb) or not times:
        raise RuntimeError('Missing picture timestamps')
    flashes = []
    lit = False
    held = 0
    for i, item in enumerate(times):
        t = float(item['best_effort_timestamp_time'])
        r, g, b = rgb[i * 768:i * 768 + 3]
        cr, cg, cb = rgb[i * 768 + 408:i * 768 + 411]
        red = cr > 175 and max(cg, cb) < 80
        white = min(r, g, b) > 195
        if white and not lit:
            flashes.append(t)
        lit = white
        if not white:
            if t < 4 / first - .08 and (b < 160 or r > 95 or g > 95):
                raise RuntimeError('Incorrect first half of the chart')
            if t > 4 / first + .08 and (b > 95 or r < 160 or g < 160):
                raise RuntimeError('Incorrect second half of the chart')
        if 4 / first + .1 < t < 4 / first + hold - .1:
            if white or not red:
                raise RuntimeError('Freeze did not hold')
            held += 1
        if red and not 4 / first - .08 <= t < 4 / first + hold + .3:
            raise RuntimeError('Freeze did not release')
    samples = array.array('h', decoded(path, '-map', '0:a:0', '-ac', '1', '-ar', '48000', '-f', 's16le'))
    audio_start = float(invoke('ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries', 'stream=start_time',
                               '-of', 'default=noprint_wrappers=1:nokey=1', path))
    clicks = []
    for i in range(0, len(samples), 240):
        t = audio_start + i / 48000
        if max(map(abs, samples[i:i + 240])) > 5000 and (not clicks or t - clicks[-1] > .15):
            clicks.append(t)
    print('Timing: flashes, clicks (ms)', [round(t * 1000) for t in flashes[:10]], [round(t * 1000) for t in clicks[:10]])
    if len(clicks) != 8 or len(flashes) != 8 or (hold and held < 20):
        raise RuntimeError('Lost or repeated markers or absent hold')
    if hold:
        start = round((4 / first + .1 - audio_start) * 48000)
        end = round((4 / first + hold - .1 - audio_start) * 48000)
        if max(map(abs, samples[start:end])) > 500:
            raise RuntimeError('Audio was not silent during hold')
    for n, click in enumerate(clicks):
        factor = first if n < 4 else last
        start = round((click - audio_start + .006) * 48000)
        tone = samples[start:start + 480]
        crossings = sum(a <= 0 < b for a, b in zip(tone, tone[1:]))
        if abs(crossings - 9 * factor) > 1.5:
            raise RuntimeError('Sound pitch did not follow speed')
    errors = [max(abs(v - e), abs(a - e), abs(v - a)) for e, v, a in zip(expected, flashes, clicks)]
    if (max(errors) > .085 or abs(audio_start + len(samples) / 48000 - duration) > .12 or
            abs(float(times[-1]['best_effort_timestamp_time']) - duration) > .13):
        raise RuntimeError('Out-of-sync, wrong speed or incorrect audio/video end')
    print('PASS: expected flash, click and A/V timing within', round(max(errors) * 1000), 'ms;',
          len(times), 'decoded frames, duration target', duration)
    return len(times)


def verify_movie(root, known, first, last, hold=0, *, started=False, capped=False):
    _, size, seconds = read_export(root, known, False, started=started)
    path = root / f'output-{len(known)}.mp4'
    print('Measurements: MP4 number, bytes, video seconds:', len(known), path.stat().st_size, seconds)
    duration = 4 / first + hold + 4 / last
    if size != (640, 360) or abs(seconds - duration) > .13:
        raise RuntimeError('Changed output dimensions or duration')
    frames = sync(path, first, last, hold)
    # Uncapped speed changes keep all 192 moving pictures. Only the 48 fps test requests a cap.
    expected = duration * 30 if capped else 192 + hold * 24
    if abs(frames - expected) > 1:
        raise RuntimeError('Wrong number of decoded frames for the selected frame limit')
    return path


def measure(stage):
    info = shell('dumpsys', 'meminfo', PACKAGE)
    pss = re.search(r'\bTOTAL PSS:\s*([0-9]{1,10})\b', info)
    disk = re.fullmatch(r'([0-9]{1,10})\s+cache', shell('run-as', PACKAGE, 'du', '-sk', 'cache'))
    if not pss or not disk:
        raise RuntimeError('Missing resource counters')
    print('Measurements:', stage, 'PSS and cache in KiB:', int(pss[1]), int(disk[1]))


def raw_player(image, x, top, width):
    # Android 15 screencap writes width, height, pixel format and colour space, then packed rows.
    # Sample the centres of 100 x 100 cells in the player only. The chart patches are solid here.
    if len(image) != 16 + 1080 * 2400 * 4 or struct.unpack_from('<III', image) not in (
            (1080, 2400, 1), (1080, 2400, 2)):  # RGBA_8888 or RGBX_8888
        raise RuntimeError('Unexpected emulator framebuffer')
    columns = [x + (2 * i + 1) * width // 200 for i in range(100)]
    pixels = bytearray()
    for j in range(100):
        row = top + (2 * j + 1) * 357 // 200
        for col in columns:
            at = 16 + (row * 1080 + col) * 4
            pixels.extend(image[at:at + 3])
    return pixels


def player_pixels(ready, layout=None, *, square=False, fast=False):
    # No device recording. Only sample the focused synthetic player on the disposable emulator.
    if (os.getenv('GITHUB_ACTIONS'), os.getenv('GITHUB_REPOSITORY'), os.getenv('GITHUB_EVENT_NAME')) != (
            'true', REPO, 'workflow_dispatch') or not any(shell('getprop', name) == '1' for name in
                                                       ['ro.boot.qemu', 'ro.kernel.qemu']):
        raise RuntimeError('Expected disposable emulator')
    # The video region is fixed between Play and Pause. During playback use the pre-play layout;
    # another UI Automator idle wait could outlast the entire two-second hold.
    rows = layout if layout is not None else locate(ready, snapshot=True)
    if not rows or rows[0].get('package') != PACKAGE or not editor_focused():
        raise RuntimeError('Wrong foreground window')
    boxes = {n.get('content-desc') or n.get('text'): [int(v) for v in re.findall(r'-?\d+', n.get('bounds', ''))]
             for n in rows if n.get('package') == PACKAGE}
    width = 357 if square else 634
    x = (1080 - width) // 2
    if 'Video preview' in boxes:
        left, top, right, bottom = boxes['Video preview']
        if abs(left - x) > 10 or abs(right - x - width) > 10 or abs(bottom - top - 357) > 10:
            raise RuntimeError('Unexpected timing player geometry')
    elif 'Play' in boxes:
        top = boxes['Play'][1] - 14 - 357
    else:
        raise RuntimeError('Missing timing preview')
    if not 0 <= top <= 500:
        raise RuntimeError('Unexpected timing preview layout')
    if fast:
        # Avoid blocking the short dip on PNG compression and starting a decoder for every sample.
        image = sp.run(['adb', '-s', SERIAL, 'exec-out', 'screencap'], capture_output=True,
                       timeout=15, check=True).stdout
        return raw_player(image, x, top, width)
    image = sp.run(['adb', '-s', SERIAL, 'exec-out', 'screencap', '-p'], capture_output=True,
                   timeout=15, check=True).stdout
    return rgb_frame(['-i', 'pipe:0'], f'crop={width}:357:{x}:{top},', image)


def preview(hold, layout=None):
    pixels = player_pixels('No audio track' if hold else 'Audio peaks near the playhead', layout)
    r, g, b = pixels[15030:15033]
    if min(r, g) < 165 or b > 95:
        raise RuntimeError('Incorrect second half of preview')
    r, g, b = pixels[15150:15153]
    if hold and (r < 165 or max(g, b) > 95):
        raise RuntimeError('Preview did not show the held red centre')
    if not hold and (min(r, g) < 165 or b > 95):
        raise RuntimeError('Preview did not resume')
    print('PASS: preview pixels for', 'held frame' if hold else 'resumed video',
          'while playing' if layout is not None else 'while paused')


def play_to_end(seconds, *, sample_hold=False, sample_motion=None):
    # Real time includes buffering, startup and Android UI sampling latency. This is a gross clock
    # check only. Decode the MP4 independently for sample alignment and sound pitch.
    layout = tap('Play', snapshot=True)
    start = time.monotonic()
    if sample_motion is not None:
        sample_motion(layout, start)
    if sample_hold:
        # Capture once near the middle of the 2–4 s hold; allow startup time on the software emulator.
        time.sleep(3.1)
        preview(True, layout)
        measure('playing across the hold')
    end = fr'0:{seconds:02d}\.000'
    locate(end + ' / ' + end, timeout=55)
    elapsed = time.monotonic() - start
    print('Timing: wall seconds until final playhead, target:', round(elapsed, 2), seconds)
    if not seconds - .5 <= elapsed <= seconds + 3.7:
        raise RuntimeError('Unexpected preview duration')
    locate('Play')


def apply_output(summary):
    # Regression: the old footer could open the system launcher. Require a normal centre tap on
    # the enabled header action and the updated editor in the same process, with no relaunch.
    rows = locate('Apply', snapshot=True)
    button = next((n for n in rows if n.get('package') == PACKAGE and n.get('clickable') == 'true'
                   and n.get('enabled') == 'true' and any(c.get('text') == 'Apply' for c in n.iter('node'))), None)
    if button is None or not editor_focused():
        raise RuntimeError('Missing focused settings action')
    left, top, right, bottom = map(int, re.findall(r'-?\d+', button.get('bounds', '')))
    if not (0 <= left < right <= 1080 and 0 < top < bottom <= 600):
        raise RuntimeError('Apply is not in the settings header')
    pid = shell('pidof', PACKAGE)
    shell('input', 'tap', (left + right) // 2, (top + bottom) // 2)
    locate('Audio peaks near the playhead')
    if not pid or shell('pidof', PACKAGE) != pid or not editor_focused():
        raise RuntimeError('Editor restarted or lost focus during settings change')
    export_summary(summary)
    print('PASS: settings applied in the same editor process')


def check_timing(root, previous, number):
    source = import_chart(root, previous, generate=generate)
    original = hashlib.sha256(source.read_bytes()).hexdigest()
    sync(source, 1, 1)
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Audio peaks near the playhead')
    measure('original')
    tap('Find')
    tap('Search here')
    # locate() ignores case. Use an alias so the query itself cannot match the Speed result.
    shell('input', 'text', 'slow')
    tap('Speed')
    tap(r'0\.5×')
    locate(r'Project length: 0:08\.000 → 0:16\.000')
    tap('Cancel')
    locate(r'0:00\.000 / 0:08\.000')
    print('PASS: in-place update, Redo, search and cancel')
    tap('Speed and freeze')
    tap('2×')
    tap('Apply')
    locate(r'0:00\.000 / 0:04\.000')
    locate('Audio peaks near the playhead')
    play_to_end(4)
    known = set()
    verify_movie(root, known, 2, 2)
    tap('Export settings')
    locate(r'Original · H\.264')
    tap('Suggested: 30 fps')
    locate('Frame rate limit: 30 fps')
    apply_output(r'Export: H\.264 · Short edge: Original · Frame cap: 30 fps · Bitrate: Original .*')
    verify_movie(root, known, 2, 2, capped=True)
    tap('Export settings')
    tap('Reset to Original')
    locate(r'Original · H\.264')
    apply_output(r'Export: Original · H\.264 .*')
    print('PASS: double speed uncapped and capped at 30 fps, same duration and pitch')
    tap('Undo')
    locate('Audio peaks near the playhead')
    tap('Preview position')
    locate(r'0:04\.000 / 0:08\.000')
    tap('Split')
    locate('Clip 2 of 2')
    tap('Speed and freeze')
    tap(r'0\.5×')
    tap('Apply')
    locate(r'0:04\.000 / 0:12\.000')
    tap(r'1 · FossEditChart.*')
    tap('Speed and freeze')
    tap('2×')
    tap('Apply')
    locate(r'0:00\.000 / 0:10\.000')
    locate('Audio peaks near the playhead')
    play_to_end(10)
    verify_movie(root, known, 2, .5)
    print('PASS: adjacent double and half speed, including sound pitch')
    tap(r'2 · FossEditChart.*')
    locate(r'0:02\.000 / 0:10\.000')
    tap('Speed and freeze')
    tap('Freeze frame')
    locate(r'Hold for 0:02\.000')
    tap('Apply')
    locate('Clip 2 of 3')
    locate(r'0:02\.000 / 0:12\.000')
    preview(True)
    measure('freeze')
    tap('Undo')
    locate(r'0:02\.000 / 0:10\.000')
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    tap('Redo')
    locate('Clip 2 of 3')
    preview(True)
    tap(r'1 · FossEditChart.*')
    locate('Audio peaks near the playhead')
    play_to_end(12, sample_hold=True)
    preview(False)
    measure('after playback')
    tap('Export a new MP4')
    # A snapshot during the request, not a peak measurement. The temporary MP4 is copied on publication.
    measure('export request')
    verify_movie(root, known, 2, .5, 2, started=True)
    if shell('run-as', PACKAGE, 'ls', '-A', 'cache/stage1-exports'):
        raise RuntimeError('Temporary output not cleaned')
    measure('after export')
    if shell('sha256sum', DEVICE_MOVIE).split()[0] != original:
        raise RuntimeError('Input bytes changed')
    print('PASS: silent freeze, restart and Redo, resumed video, four separate MP4s and unchanged source')
