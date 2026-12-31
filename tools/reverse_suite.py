# SPDX-License-Identifier: GPL-3.0-or-later
"""Disposable Android 15 reverse checks using a generated frame counter and two test channels."""
import array
import hashlib
import json
import re
import subprocess as sp
import time
from device_update import (DEVICE_MOVIE, PACKAGE, adb, bar_contrast, import_chart, install, invoke, launch,
                           locate, project_action, read_export, select_file, shell, tap)
from background_suite import background_export, reopen
from recovery_suite import check_links, disabled, private_copy, protection, save_copy
from timing_suite import decoded, measure, play_to_end, player_pixels


def generate(source, size):
    assert size == '1280x720'
    # Three-frame white flashes. A nine-bit number identifies every picture, including both sides
    # of each two-second GOP. The one-pixel bars disappear if an editing proxy replaces the source.
    picture = ("color=blue:size=1280x720:rate=24,drawbox=c=yellow:t=fill:enable='gte(t,6)',"
               "drawbox=x=440:y=240:w=400:h=240:c=white:t=fill:enable='between(mod(n,24),6,8)',"
               "drawbox=x=0:y=520:w=1280:h=200:c=black:t=fill")
    for bit in range(9):
        picture += f",drawbox=x={80 + 120 * bit}:y=560:w=80:h=120:c=white:t=fill:enable='bitand(n,{1 << bit})'"
    picture += '[src];color=black:size=256x160:rate=24,drawgrid=w=2:h=160:t=1:c=white[bars];[src][bars]overlay=32:32'
    # Test signals: each 125 ms burst has different left/right frequencies and identifies its second.
    audio = "aevalsrc='" + '|'.join(f'if(between(mod(t,1),0.25,0.375),0.5*sin(2*PI*({f}+80*floor(t))*t),0)'
                                    for f in [500, 1900]) + "':s=48000"
    invoke('ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', picture, '-f', 'lavfi', '-i', audio,
           '-t', '12', '-threads', '2', '-c:v', 'libx264', '-preset', 'veryfast', '-pix_fmt', 'yuv420p',
           '-g', '48', '-sc_threshold', '0', '-bf', '2', '-c:a', 'aac', '-movflags', '+faststart', source)


def frame_number(rgb, width, height):
    number = 0
    for bit in range(9):
        x, y = (120 + 120 * bit) * width // 1280, 620 * height // 720
        offset = 3 * (y * width + x)
        patch = rgb[offset:offset + 3]
        if len(patch) != 3 or (max(patch) > 70 and min(patch) < 180):
            raise RuntimeError('Missing black or white picture counter')
        if min(patch) >= 180:
            number += 1 << bit
    return number


def verify_chart(path, pieces):
    # Independent expected order: whole synthetic seconds with direction +1 or -1.
    expected = [n for start, end, direction in pieces for n in list(range(start * 24, end * 24))[::direction]]
    duration = len(expected) / 24
    times = json.loads(invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
                              'frame=best_effort_timestamp_time', '-of', 'json', path))['frames']
    rgb = decoded(path, '-map', '0:v:0', '-vf', 'scale=32:18:flags=area,format=rgb24', '-fps_mode', 'passthrough',
                  '-threads', '1', '-f', 'rawvideo')
    if len(times) != len(expected) or len(rgb) != len(expected) * 1728:
        print('Timing: decoded frame count and target:', len(times), len(expected))
        raise RuntimeError('Lost or repeated frames')
    flashes = []
    for i, n in enumerate(expected):
        t = float(times[i]['best_effort_timestamp_time'])
        frame = rgb[i * 1728:(i + 1) * 1728]
        actual = frame_number(frame, 32, 18)
        if n != actual or abs(t - i / 24) > .05:
            print('Timing: output index, expected and measured counter, timestamp ms:', i, n, actual, round(t * 1000))
            raise RuntimeError('Incorrect picture order or timestamps')
        r, g, b = frame[816:819]  # x=16, y=8
        if 6 <= n % 24 <= 8:
            if min(r, g, b) < 180:
                raise RuntimeError('Missing flash')
            if not flashes or t - flashes[-1][0] > .2:
                flashes.append((t, i / 24, n // 24))
        elif (n < 144 and (max(r, g) > 90 or b < 165)) or (n >= 144 and (min(r, g) < 165 or b > 90)):
            raise RuntimeError('Incorrect blue or yellow picture')
    if len(flashes) != duration:
        raise RuntimeError('Missing visual markers')
    verify_stereo(path, duration, flashes)
    print('PASS: every picture index, stereo order and both track clocks;', len(expected), 'frames, seconds:', duration)


def verify_stereo(path, duration, flashes, *, speeds=None, hold=None):
    sound = json.loads(invoke('ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries',
                              'stream=channels,start_time', '-of', 'json', path))['streams']
    if len(sound) != 1 or sound[0]['channels'] != 2 or not flashes:
        raise RuntimeError('Missing stereo or visual markers')
    audio_start = float(sound[0]['start_time'])
    pcm = array.array('h', decoded(path, '-map', '0:a:0', '-ar', '48000', '-f', 's16le'))
    if abs(audio_start + len(pcm) / 96000 - duration) > .12:
        raise RuntimeError('Unexpected end of stereo sound')
    errors = []
    for channel, base in enumerate([500, 1900]):
        samples = pcm[channel::2]
        if hold:
            start, end = (round((t - audio_start) * 48000) for t in hold)
            if max(map(abs, samples[start:end])) > 500:
                raise RuntimeError('Sound during the silent hold')
        bursts = []
        quiet = 0
        for i in range(0, len(samples), 240):
            if max(map(abs, samples[i:i + 240])) > 5000:
                if not bursts or quiet >= 20:
                    bursts.append(i)
                quiet = 0
            else:
                quiet += 1
        if len(bursts) != len(flashes):
            raise RuntimeError('Missing or repeated stereo bursts')
        for (video, target, second), start in zip(flashes, bursts):
            audio = audio_start + start / 48000
            errors.append(max(abs(video - target), abs(audio - target), abs(video - audio)))
            factor = speeds[second] if speeds else 1
            tone = samples[start + 480:start + 2880] if factor == 2 else samples[start + 960:start + 3360]
            frequency = 20 * sum(a <= 0 < b for a, b in zip(tone, tone[1:]))
            if abs(frequency - (base + 80 * second) * factor) > 35:
                print('Timing: channel, source second, estimated frequency:', channel, second, frequency)
                raise RuntimeError('Sound order or stereo channel mismatch')
    print('Timing: paired flashes and stereo bursts, worst A/V or target error ms:', len(flashes), round(max(errors) * 1000))
    if max(errors) > .085:
        raise RuntimeError('Stereo and picture timing mismatch')


def preview(expected):
    rgb = player_pixels('Audio peaks near the playhead')
    actual = frame_number(rgb, 100, 100)
    print('Measurements: paused preview picture and target:', actual, expected)
    r, g, b = rgb[15150:15153]
    blue = b > 165 and max(r, g) < 90
    yellow = min(r, g) > 165 and b < 90
    if actual != expected or not (blue if expected < 144 else yellow):
        raise RuntimeError('Wrong paused reverse picture')


def check_motion(samples, mixed):
    # Counter 144..287 is yellow, 0..143 blue. Reconstruct the played clock from the fixture,
    # rather than assuming the cut has happened at a fixed time after the verification request.
    halves = [[], []]
    previous = -1
    for before, after, n in samples:
        second = n < 144
        played = 144 + n if mixed and second else 287 - n
        if not 0 <= n < 288 or played <= previous:
            raise RuntimeError('Wrong playback direction or stalled preview')
        if not before - 2.75 <= played / 24 <= after + .5:
            raise RuntimeError('Preview picture outside the playback clock window')
        halves[int(second)].append(played)
        previous = played
    if any(len(part) < 2 or part[-1] - part[0] < 18 for part in halves):
        raise RuntimeError('Insufficient motion in one or both halves')


def motion(layout, start, mixed=False):
    samples = []
    for second in (3.25, 4.75, 6, 8.5, 10, 11.5):
        time.sleep(max(0, start + second - time.monotonic()))
        before = time.monotonic() - start
        pixels = player_pixels(None, layout)
        after = time.monotonic() - start
        n = frame_number(pixels, 100, 100)
        samples.append((before, after, n))
        print('Measurements: playback sample start/end ms and counter:', round(before * 1000), round(after * 1000), n)
        # Outside the flashing patch and the bars. A blank surface is not a valid counter zero.
        r, g, b = pixels[15030:15033]
        if not (b > 165 and max(r, g) < 90 if n < 144 else min(r, g) > 165 and b < 90):
            raise RuntimeError('Missing or incorrect playback picture behind the counter')
    check_motion(samples, mixed)


def export(root, known, pieces, *, low=False):
    # Wrapped labels on a recovered timeline can push this action below the fold.
    scrolled = not tap('Export a new MP4', timeout=4, required=False)
    if scrolled:
        shell('input', 'swipe', 1035, 2180, 1035, 1220, 320)
        tap('Export a new MP4')
    if low:
        locate(r'Export from low-resolution recovery\?')
        tap('Export with less detail')
    _, size, seconds = read_export(root, known, False, started=True)
    if scrolled:
        shell('input', 'swipe', 1035, 1000, 1035, 2250, 320)
    path = root / f'output-{len(known)}.mp4'
    print('Measurements: output number, bytes and video seconds:', len(known), path.stat().st_size, seconds)
    duration = sum(end - start for start, end, _ in pieces)
    if size != ((640, 360) if low else (1280, 720)) or abs(seconds - duration) > .13:
        raise RuntimeError('Wrong resolution or duration')
    if not low and min(bar_contrast(path, t) for t in (1, duration - 1)) < 100:
        raise RuntimeError('Lost original detail on a reversed or forward piece')
    verify_chart(path, pieces)
    if shell('run-as', PACKAGE, 'ls', '-A', 'cache/stage1-exports'):
        raise RuntimeError('Temporary export remained')


def cache_entries(count):
    entries = shell('run-as', PACKAGE, 'ls', '-A', 'cache/reverse-cuts').splitlines()
    if len(entries) != count or any(not re.fullmatch(r'v1-[a-f0-9]{64}-[a-f0-9]{64}\.mp4', name) for name in entries):
        raise RuntimeError('Wrong number of reverse files or scratch left behind')
    if 'isForeground=true' in shell('dumpsys', 'activity', 'services', PACKAGE):
        raise RuntimeError('Service still active after preparing the reverse')
    return set(entries)


def prepare():
    locate('Prepare reverse')
    disabled('Play')
    tap('Prepare reverse')
    locate('Audio peaks near the playhead', timeout=180)


def start_reverse():
    tap('Reverse')
    tap('Reverse piece')
    return locate('Reversing video', snapshot=True, timeout=60)


def evict_cut(known):
    # Simulate clearing just the single, validated disposable cut. The open player can still hold
    # a descriptor. Export must detect the missing entry before starting a new movie.
    name, = cache_entries(1)
    try:
        shell('run-as', PACKAGE, 'rm', 'cache/reverse-cuts/' + name)
    except sp.SubprocessError:
        raise RuntimeError('Could not evict synthetic cut') from None
    tap('Export a new MP4')
    locate('A source or reverse file changed.*')
    tap('Dismiss')
    if set(shell('ls', '/sdcard/Movies/FossEdit').splitlines()) != known:
        raise RuntimeError('Export bypassed a missing reverse cut')
    cache_entries(0)
    prepare()
    preview(287)
    cache_entries(1)
    print('PASS: missing cut refused export, no forward fallback, explicit rebuild restored the reverse')


def verify_variable(path):
    # Compare every reversed sample and display interval at a 24 -> 12 fps source boundary.
    frames = list(range(48)) + list(range(49, 96, 2))
    expected = list(zip(frames, frames[1:] + [96]))[::-1]
    times = json.loads(invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
                              'frame=best_effort_timestamp_time', '-of', 'json', path))['frames']
    rgb = decoded(path, '-vf', 'transpose=clock,scale=32:18:flags=area,format=rgb24', '-fps_mode',
                  'passthrough', '-threads', '1', '-f', 'rawvideo')
    if len(times) != len(expected) or len(rgb) != len(expected) * 1728:
        raise RuntimeError('Lost variable-rate pictures')
    worst = 0
    for i, (number, end) in enumerate(expected):
        if frame_number(rgb[i * 1728:(i + 1) * 1728], 32, 18) != number:
            raise RuntimeError('Wrong rotation or order of variable-rate pictures')
        worst = max(worst, abs(float(times[i]['best_effort_timestamp_time']) - (96 - end) / 24))
    print('Timing: variable-rate picture count and maximum timestamp error ms:', len(expected), round(worst * 1000))
    if worst > .015:
        raise RuntimeError('Wrong display intervals on variable-rate reverse')


def check_variable(root, source, known):
    project_action('Close project')
    clip = root / 'Variable.mp4'
    small = root / 'silent.mp4'
    invoke('ffmpeg', '-v', 'error', '-i', source, '-an', '-t', '4', '-vf',
           "select='lt(n,48)+eq(mod(n,2),1)',scale=640:360", '-fps_mode', 'vfr', '-threads', '2',
           '-c:v', 'libx264', '-preset', 'veryfast', '-g', '24', '-bf', '0', small)
    invoke('ffmpeg', '-v', 'error', '-display_rotation', '90', '-i', small, '-c', 'copy', clip)
    dest = '/sdcard/Download/' + clip.name
    adb('push', clip, '/data/local/tmp/' + clip.name)
    shell('cp', '/data/local/tmp/' + clip.name, dest)
    shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + dest)
    tap('Import video')
    select_file(r'Variable(?:\.mp4)?')
    locate('No audio track')
    tap('Reverse')
    locate(r'Source: 0:00\.000 → 0:04\.000')
    tap('Reverse piece')
    locate('Reversed', timeout=90)
    locate('No audio track')
    play_to_end(4)
    _, size, seconds = read_export(root, known, False, audio=False)
    if size not in {(360, 640), (640, 360)} or abs(seconds - 4) > .09:
        raise RuntimeError('Incorrect rotated silent MP4 dimensions or length')
    verify_variable(root / f'output-{len(known)}.mp4')
    if shell('sha256sum', dest).split()[0] != hashlib.sha256(clip.read_bytes()).hexdigest():
        raise RuntimeError('Changed silent source')
    print('PASS: reversed silent variable-rate portrait, no new sound track, preserved rotation and original')


def check_reverse(root, previous, number):
    source = import_chart(root, previous, '1280x720', generate=generate)
    original = hashlib.sha256(source.read_bytes()).hexdigest()
    if int(invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=has_b_frames',
                  '-of', 'default=noprint_wrappers=1:nokey=1', source)) < 1:
        raise RuntimeError('Generated fixture is missing B-frame coverage')
    verify_chart(source, [(0, 12, 1)])
    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    preview(0)
    measure('original')
    tap('Find')
    tap('Search here')
    shell('input', 'text', 'backwards')
    tap('Reverse')
    locate(r'Source: 0:00\.000 → 0:12\.000')
    tap('Cancel')
    preview(0)
    print('PASS: in-place update, Redo, Find and cancelled draft')

    # Use the same task snapshot for the tap. Another idle wait could miss the encoding window.
    task = start_reverse()
    button = next(n for n in task if n.get('text') == 'Cancel' and n.get('package') == PACKAGE)
    left, top, right, bottom = map(int, re.findall(r'\d+', button.get('bounds', '')))
    shell('input', 'tap', (left + right) // 2, (top + bottom) // 2)
    locate('Cancelled before finishing.*')
    tap('Dismiss')
    preview(0)
    cache_entries(0)
    start_reverse()
    background_export()
    shell('am', 'force-stop', PACKAGE)
    reopen()
    locate('The last task was interrupted.*')
    tap('Dismiss')
    preview(0)
    cache_entries(0)
    tap('Redo')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    print('PASS: cancellation and background interruption preserved forward playback and Redo; no partial files')

    tap('Preview')
    tap('Use low-resolution proxies')
    locate('Proxy preview · 640 × 360', timeout=150)
    locate('Audio peaks near the playhead')
    tap('Reverse')
    began = time.monotonic()
    tap('Reverse piece')
    locate('Reversing video', timeout=60)
    measure('encoding')
    background_export()
    reopen()
    locate('Reversed', timeout=180)
    print('Timing: reverse request to visible direction, including UI sampling:', round(time.monotonic() - began, 2))
    locate('Original preview · No proxy for this clip')
    preview(287)
    measure('prepared')
    files = cache_entries(1)
    play_to_end(12, sample_motion=motion)
    preview(0)
    known = set()
    export(root, known, [(0, 12, -1)])
    measure('after reverse export')
    print('PASS: preview endpoints and full-size reverse export with an active 360p editing proxy')

    tap('Undo')
    preview(0)
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    tap('Redo')
    locate('Reversed')
    prepare()
    preview(287)
    if cache_entries(1) != files:
        raise RuntimeError('A verified unchanged cut was replaced')
    tap('Preview position')
    locate(r'0:06\.000 / 0:12\.000')
    preview(143)
    tap('Split')
    locate('Clip 2 of 2')
    locate('Prepare reverse')
    tap('Reverse')
    locate(r'Source: 0:06\.000 → 0:00\.000')
    tap('Play forward')
    prepare()
    preview(0)
    cache_entries(2)
    tap(r'1 · FossEditChart.*')
    preview(287)
    play_to_end(12, sample_motion=lambda rows, start: motion(rows, start, mixed=True))
    preview(143)
    export(root, known, [(6, 12, -1), (0, 6, 1)])
    print('PASS: restart, Redo, cache verification, mid-clip seek, split and mixed reverse/forward output')

    tap('Roll cut 1 / 2')
    locate(r'Roll cut 1 / 2 · 0:06\.000')
    # Left can extend down to zero; right cannot extend before zero. The slider centre adds 3 s.
    tap('Roll cut 1 / 2', bottom=True)
    locate('Prepare reverse')
    locate(r'0:0[89]\.\d{3} / 0:12\.000')
    tap('Undo')
    locate('Audio peaks near the playhead')
    tap(r'1 · FossEditChart.*')
    tap('Start of FossEditChart.*')
    locate('Prepare reverse')
    locate(r'0:00\.000 / 0:0[89]\.\d{3}')
    tap('Undo')
    preview(287)
    print('PASS: rolling cut preserved length, reverse Start shortened the timeline, Undo restored both')

    project_action('Free up space')
    locate('Thumbnails and peaks: .*Reversed pieces: .*?[1-9].*')
    tap('Free up space', bottom=True)
    locate('Removed .* of rebuildable preview data.*')
    tap('Dismiss')
    cache_entries(0)
    prepare()
    preview(287)
    cache_entries(1)
    measure('after rebuilding one half')
    evict_cut(known)
    protection('FossEditChart.*')
    save_copy('Low resolution')
    protected = private_copy()
    held = '/data/local/tmp/RetainedChart.mp4'
    shell('mv', DEVICE_MOVIE, held)
    check_links()
    rows = locate('I cannot relink · Review recovery copies', snapshot=True)
    labels = [n.get('text') for n in rows]
    if 'Relink video' not in labels or labels.index('Relink video') >= labels.index('I cannot relink · Review recovery copies'):
        raise RuntimeError('Relink must come before recovery')
    disabled('Export a new MP4')
    tap('I cannot relink · Review recovery copies')
    locate('Low resolution recovery .*640 × 360')
    tap('Verify and use')
    locate('Using low-resolution recovery .*')
    prepare()
    cache_entries(2)
    if not tap('Export a new MP4', timeout=4, required=False):
        shell('input', 'swipe', 1035, 2180, 1035, 1220, 320)
        tap('Export a new MP4')
    locate(r'Export from low-resolution recovery\?')
    tap('Cancel')
    if set(shell('ls', '/sdcard/Movies/FossEdit').splitlines()) != known:
        raise RuntimeError('Cancelling the recovery warning created output')
    export(root, known, [(6, 12, -1), (0, 6, 1)], low=True)
    if private_copy() != protected or shell('sha256sum', held).split()[0] != original:
        raise RuntimeError('Changed original or protected copy')
    print('PASS: cleared and rebuilt, relink first, independent recovery inputs, repeated warning, intact originals and copies')
    if not locate('Projects', timeout=4, required=False):
        shell('input', 'swipe', 1035, 1000, 1035, 2250, 320)
    check_variable(root, source, known)
