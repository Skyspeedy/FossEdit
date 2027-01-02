# SPDX-License-Identifier: GPL-3.0-or-later
"""Two edits of the generated stereo counter chart, only on the disposable Android 15 emulator."""
import hashlib
import json
import re
import time
from device_update import (DEVICE_MOVIE, PACKAGE, append_long_chart, bar_contrast, editor_focused, import_chart,
                           install, invoke, launch, locate, read_export, shell, tap)
from background_suite import clean_stop
from framing_suite import scroll_to
from reverse_suite import generate, verify_chart, verify_stereo
from timing_suite import decoded, measure, play_to_end, player_pixels


def frames(square):
    # Expected presentation time and original picture number. The first edit is a simple split
    # at 6 s. The second is reverse 2x, a two-second silent hold of frame 144, then forward 0.5x.
    if not square:
        return [(n / 24, n) for n in range(288)]
    return ([(i / 48, 143 - i) for i in range(144)] + [(3 + i / 24, 144) for i in range(48)] +
            [(5 + i / 12, 144 + i) for i in range(144)])


def fade(t, square):
    if not square:
        return -max(0, 1 - abs(t - 6) / 2)
    # The requested four-second black dip must shrink to two when one side is a two-second hold.
    return max(0, 1 - abs(t - 5)) - max(0, 1 - abs(t - 3))


def patches(picture, side, square):
    def at(x, y):
        i = 3 * (int(y * side) * side + int(x * side))
        return tuple(picture[i:i + 3])

    y = .5 + (620 / 720 - .5) * (9 / 16 if square else 1)
    return [at(.1, .5), at(.5, .5), *(at((i + 1) * 120 / 1280, y) for i in range(9)), at(.7, .1)]


def expected(n, opacity, square):
    colour = (0, 0, 1) if n < 144 else (1, 1, 0)
    flash = (1, 1, 1) if 6 <= n % 24 <= 8 else colour
    values = [colour, flash, *((n >> i & 1,) * 3 for i in range(9)), (0, 1, 1) if square else colour]
    return [tuple(round(255 * (v * (1 - abs(opacity)) + max(0, opacity))) for v in rgb) for rgb in values]


def error(actual, wanted):
    return max(abs(a - b) for a, b in zip(actual, wanted, strict=True))


def verify_dips(path, square):
    timeline = frames(square)
    times = json.loads(invoke('ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
                              'frame=best_effort_timestamp_time', '-of', 'json', path))['frames']
    data = decoded(path, '-map', '0:v:0', '-vf', 'scale=64:64:flags=area,format=rgb24', '-fps_mode', 'passthrough',
                   '-threads', '1', '-f', 'rawvideo')
    stride = 64 * 64 * 3
    if len(times) != len(timeline) or len(data) != stride * len(timeline):
        print('Timing: picture count and expected count:', len(times), len(timeline))
        raise RuntimeError('Lost or repeated transition pictures')
    flashes = []
    worst = 0
    for i, (t, n) in enumerate(timeline):
        actual = patches(data[i * stride:(i + 1) * stride], 64, square)
        wanted = expected(n, fade(t, square), square)
        differences = [error(a, b) for a, b in zip(actual, wanted)]
        offset = float(times[i]['best_effort_timestamp_time']) - t
        peak = max(differences)
        if abs(offset) > .05 or peak > 40:
            print('Measurements: frame index, patch number, largest channel error and timestamp offset ms:',
                  i, differences.index(peak), peak, round(offset * 1000))
            raise RuntimeError('Wrong transition, letterbox, frame order or presentation time')
        worst = max(worst, peak)
        if n % 24 == (8 if square and n < 144 else 6):
            # A reference timestamp is useful for sync only if there is a distinguishable flash.
            # The first flash after six seconds has only 1/8 contrast (32 levels).
            if error(actual[1], actual[0]) < 20:
                raise RuntimeError('Lost the visible sync patch inside a dip')
            flashes.append((t + offset, t, n // 24))
    if len(flashes) != 12:
        raise RuntimeError('Incorrect marker count')
    verify_stereo(path, 17 if square else 12, flashes, speeds=[2] * 6 + [.5] * 6 if square else None,
                  hold=(3.12, 4.88) if square else None)
    print('PASS: transition checks on', len(times), 'frames including counters, sync patches and canvas;',
          'worst channel error:', worst)


def start_export():
    scrolled = not tap('Export a new MP4', timeout=4, required=False)
    if scrolled:
        shell('input', 'swipe', 1035, 2180, 1035, 1220, 320)
        tap('Export a new MP4')
    return scrolled


def restore_scroll(scrolled):
    if scrolled:
        shell('input', 'swipe', 1035, 1000, 1035, 2250, 320)


def cancel_export(root, source):
    # Extend the tail well past the test cut to keep the task active while Android exposes Cancel.
    shell('mkdir', '-p', '/sdcard/Movies')
    extra, dest = append_long_chart(root, source)
    locate('Clip 3 of 3')
    scrolled = start_export()
    locate('Exporting MP4')
    measure('encoding before cancellation')
    tap('Cancel')
    locate('Cancelled before finishing.*')
    tap('Dismiss')
    restore_scroll(scrolled)
    locate('Audio peaks near the playhead')
    clean_stop()
    if shell('sha256sum', dest).split()[0] != hashlib.sha256(extra.read_bytes()).hexdigest():
        raise RuntimeError('Changed the extension chart')
    tap('Undo')
    locate(BLACK)
    locate('Clip 2 of 2')
    print('PASS: cancelled transition export, service and scratch cleared, no output and cut preserved')


def export(root, known, square=False):
    scrolled = start_export()
    measure('export request')
    _, size, seconds = read_export(root, known, False, started=True)
    restore_scroll(scrolled)
    path = root / f'output-{len(known)}.mp4'
    print('Measurements: MP4 number, bytes and video seconds:', len(known), path.stat().st_size, seconds)
    if size != ((720, 720) if square else (1280, 720)) or abs(seconds - (17 if square else 12)) > .13:
        raise RuntimeError('Incorrect transition movie size or duration')
    if not square and min(bar_contrast(path, t) for t in (1, 11)) < 100:
        raise RuntimeError('Proxy detail in the original export')
    verify_dips(path, square)
    if shell('run-as', PACKAGE, 'ls', '-A', 'cache/stage1-exports'):
        raise RuntimeError('Temporary export remained')
    measure('after export')


def bounds(rows, label, *, description=False):
    if not rows or rows[0].get('package') != PACKAGE or not editor_focused():
        raise RuntimeError('Expected synthetic editor window')
    for node in rows:
        if node.get('package') != PACKAGE or node.get('enabled') != 'true':
            continue
        if not re.fullmatch(label, node.get('content-desc' if description else 'text', '')):
            continue
        left, top, right, bottom = map(int, re.findall(r'-?\d+', node.get('bounds', '')))
        if 0 <= left < right <= 1080 and 0 < top < bottom < 2340:
            return left, top, right, bottom
    raise RuntimeError('Missing or out-of-bounds test gesture target')


def seek_slider(label, fraction):
    rows = locate(label, snapshot=True)
    left, top, right, bottom = bounds(rows, label, description=True)
    if right - left < 900 or not 0 <= fraction <= 1:
        raise RuntimeError('Unexpected preview slider width or target')
    shell('input', 'tap', round(left + fraction * (right - left)), (top + bottom) // 2)


def paused(target, square=False):
    duration = 17 if square else 12
    seek_slider('Preview position', target / duration)
    still = square and 3 <= target < 5
    ready = 'No audio track' if still else 'Audio peaks near the playhead'
    rows = locate(ready, snapshot=True)
    clock = re.compile(fr'0:(\d\d\.\d\d\d) / 0:{duration}\.000')
    position = next((m for node in rows if (m := clock.fullmatch(node.get('text', '')))), None)
    if not position or abs(float(position[1]) - target) > .32:
        raise RuntimeError('Seek missed the requested part of the dip')
    t = float(position[1])
    actual = patches(player_pixels(ready, rows, square=square), 100, square)
    wanted = expected(0 if t < (3 if square else 6) else 144, fade(t, square), square)
    peak = max(error(actual[i], wanted[i]) for i in (0, -1))
    print('Measurements: paused dip time ms, target signed opacity percent, channel error:',
          round(t * 1000), round(100 * fade(t, square)), peak)
    if peak > 42:
        raise RuntimeError('Wrong paused dip on picture or background')


def moving_samples(rows, start, *, square):
    # Keep a time budget for observing the final playhead, even on a busy runner.
    # Start square capture immediately so slow screenshots can reach both dip sides in time.
    first, last = (0, 7) if square else (4, 11)
    for i in range(1 + 4 * (last - first)):
        time.sleep(max(0, start + first + i / 4 - time.monotonic()))
        before = time.monotonic() - start
        if before > last + .25:
            break
        pixels = patches(player_pixels(None, rows, square=square, fast=True), 100, square)
        yield before, time.monotonic() - start, pixels


def check_motion(samples):
    # Infer elapsed time from the source picture itself. A black screen cannot identify a frame.
    sides = [False, False]
    previous = -1
    first_seen_end = 0
    for before, after, pixels in samples:
        level = max(pixels[0])
        if level < 42:
            continue
        n = sum(1 << bit for bit, patch in enumerate(pixels[2:11]) if min(patch) > level / 2)
        t = n / 24
        if not before - 2.75 <= t <= after + .5 or not 0 <= n < 288:
            raise RuntimeError('Unexpected picture number during fade playback')
        peak = max(error(a, b) for a, b in zip(pixels, expected(n, fade(t, False), False), strict=True))
        print('Measurements: sample start/end ms, counter, target darkness percent and channel error:',
              round(before * 1000), round(after * 1000), n, round(-100 * fade(t, False)), peak)
        if peak > 35:
            raise RuntimeError('Playback did not fade at the displayed picture time')
        # A second read of one displayed frame is not evidence of movement. Require a later
        # counter beyond the fade, keep the time bounds above and reject sustained repeats.
        if n < previous or (n == previous and before - first_seen_end > .5):
            raise RuntimeError('Backward or stalled picture during fade playback')
        if n == previous:
            continue
        previous, first_seen_end = n, after
        # Slow emulator screenshots can land near the fade's trailing edge. A 15% dip is
        # still visibly measurable, and the full chart-patch comparison above verifies it.
        if .15 < -fade(t, False) < .84:
            sides[int(n >= 144)] = True
        if n >= 192 and all(sides):
            return
    raise RuntimeError('Missing moving transition samples before, after or through the dip')


def motion(rows, start):
    check_motion(moving_samples(rows, start, square=False))
    measure('playing through dip')


def hold_motion(rows, start):
    # The held picture is yellow (red+green) against cyan. Black reduces green, white adds blue.
    # Only count observations where the nine counter patches also identify the frozen frame.
    samples = []
    for before, after, pixels in moving_samples(rows, start, square=True):
        _, green, blue = pixels[0]
        opacity = (green + blue) / 255 - 1
        if not .1 < abs(opacity) < .87:
            continue
        wanted = expected(144, opacity, True)
        if max(error(a, b) for a, b in zip(pixels, wanted)) > 24:
            continue
        # The two one-second sides span t=3..5. Playback startup time varies by host.
        if before - 2.75 <= 4 + opacity <= after + .5:
            samples.append((before, after, opacity))
            print('Measurements: active hold sample start/end ms and signed opacity percent:',
                  round(before * 1000), round(after * 1000), round(opacity * 100))
    if not any(a < 0 < b and b - a > .5 and t - v - .25 <= b - a <= u - s + .25
               for s, v, a in samples for t, u, b in samples if s < t):
        raise RuntimeError('Missing progression from black to white across the playing still')
    measure('playing across both dips')


CUT = 'Transition 1 / 2'
BLACK = r'1 / 2 · Dip to black · 0:04\.000'
SHORT = r'1 / 2 · Dip to black · Shortened to 0:0[0-3]\.\d00 from 0:04\.000'
INACTIVE = r'1 / 2 · Dip to black · Inactive · 0:04\.000 needs longer pieces'


def hold_drag(x, y, end, held, moved, *, cancel=False):
    # Android's draganddrop may cross touch slop before Compose handles the long press.
    # Check both UI states with the finger still down, then independently check the commit.
    if not 0 < x < end < 1080 or not 0 < y < 2340 or not editor_focused():
        raise RuntimeError('Unexpected test drag path')
    current = x
    release = 'CANCEL'
    shell('input', 'motionevent', 'DOWN', x, y)
    try:
        if held is not None:
            locate(held, timeout=8)
            print('PASS: editor recognized the stationary long press')
        for i in range(1, 9):
            current = x + (end - x) * i // 8
            shell('input', 'motionevent', 'MOVE', current, y)
        locate(moved, timeout=8)
        print('PASS: editor displayed the expected drag draft')
        if not cancel:
            release = 'UP'
    finally:
        shell('input', 'motionevent', release, current, y)


def check_shortened(rows):
    # The committed roll selects the right clip and puts the playhead at its start.
    pattern = re.compile(r'0:(\d{2})\.(\d{3}) / 0:12\.000')
    labels = [node.get('text', '') for node in rows if node.get('package') == PACKAGE]
    clock = next((m for label in labels if (m := pattern.fullmatch(label))), None)
    if not clock or 'Clip 2 of 2' not in labels:
        raise RuntimeError('Missing committed cut position or selection')
    cut = int(clock[1]) * 1000 + int(clock[2])
    fitted = (12000 - cut) // 100 * 100
    if not 200 <= fitted < 4000 or (
            f'1 / 2 · Dip to black · Shortened to 0:0{fitted // 1000}.{fitted % 1000:03d} from 0:04.000'
            not in labels):
        raise RuntimeError('Shortened duration disagrees with the committed cut')
    print('PASS: cut and fitted black dip ms:', cut, fitted)


def roll_slider():
    label = 'Roll cut 1 / 2'
    left, top, right, bottom = bounds(locate(label, snapshot=True), label, description=True)
    if right - left < 900:
        raise RuntimeError('Unexpected roll slider width')
    # This slider starts centred on a 6 s cut. Observe the shortened draft before lifting.
    hold_drag((left + right) // 2, (top + bottom) // 2, left + (right - left) * 4 // 5, None, SHORT)


def check_gestures():
    def roll(cancel, endpoint=False):
        rows = locate(CUT, snapshot=True)
        l, t, r, b = bounds(rows, CUT, description=True)
        x, y = (l + r) // 2, (t + b) // 2
        # The full 280 dp edit window is 490 px at the test density. Pass its half-width
        # to clamp the cut to the final legal millisecond regardless of motion coalescing.
        hold_drag(x, y, x + (270 if endpoint else 135), r'Roll cut 1 / 2 · 0:06\.000',
                  INACTIVE if endpoint else SHORT, cancel=cancel)

    roll(cancel=True)
    locate(BLACK)
    locate(r'0:03\.500 / 0:12\.000')
    locate('Audio peaks near the playhead')
    tap('History')
    locate('Applied: 3 · Redo: 1 · Limit: 50')
    locate('4 · Transition · Can redo')
    tap('Close')
    print('PASS: interrupted junction drag restored preview, dip and Redo branch')
    roll(cancel=False)
    check_shortened(locate('Clip 2 of 2', snapshot=True))
    tap('Undo')
    locate(BLACK)
    print('PASS: long-press junction roll shortened the dip, retained length and Undo restored it')
    tap(CUT)
    tap('Roll cut 1 / 2')
    locate(r'Roll cut 1 / 2 · 0:06\.000')
    roll_slider()
    check_shortened(locate('Clip 2 of 2', snapshot=True))
    tap('Undo')
    locate(BLACK)
    roll(cancel=False, endpoint=True)
    locate(r'0:11\.999 / 0:12\.000')
    locate(INACTIVE)
    tap('Undo')
    locate(BLACK)
    print('PASS: original four-second request went inactive at 11999 ms and returned on Undo')
    rows = locate(CUT, snapshot=True)
    l, t, r, b = bounds(rows, '1 · FossEditChart.*')
    left, _, right, _ = bounds(rows, '2 · FossEditChart.*')
    hold_drag((l + r) // 2, (t + b) // 2, (left + right) // 2,
              'Move clip 1 to position 1', 'Move clip 1 to position 2')
    locate('Clip 2 of 2')
    tap(CUT)
    locate('No transition')
    if locate('Total duration.*', required=False, timeout=3):
        raise RuntimeError('Dip transferred to the new neighbours')
    tap('Cancel')
    tap('Undo')
    locate(BLACK)
    print('PASS: independent clip reorder and restored neighbours')


def check_transitions(root, previous, number):
    source = import_chart(root, previous, '1280x720', generate=generate)
    original = hashlib.sha256(source.read_bytes()).hexdigest()
    verify_chart(source, [(0, 12, 1)])
    locate('Audio peaks near the playhead')
    tap('Preview position')
    locate(r'0:06\.000 / 0:12\.000')
    tap('Split')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    tap('Redo')
    locate('Clip 1 of 2')
    locate('Audio peaks near the playhead')
    measure('original')
    tap('Find')
    tap('Search here')
    shell('input', 'text', 'fade')
    tap('Dip to white')
    locate(r'Total duration · 0:01\.000')
    tap('Cancel')
    tap(CUT)
    locate(r'Transition 1 / 2 · 0:06\.000')
    tap('Dip to black')
    tap('4 s')
    tap('Apply')
    locate(BLACK)
    locate(r'0:03\.500 / 0:12\.000')
    tap('History')
    locate('3 · Transition · Applied')
    tap('Close')
    tap(CUT)
    tap('2 s')
    tap('Apply')
    locate(r'1 / 2 · Dip to black · 0:02\.000')
    tap('Undo')
    locate(BLACK)
    tap(CUT)
    tap('No transition')
    tap('Apply')
    locate(r'0:05\.500 / 0:12\.000')
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    tap('Undo')
    locate(BLACK)
    tap('Redo')
    locate(r'0:05\.500 / 0:12\.000')
    tap('Undo')
    locate(BLACK)
    print('PASS: signed update, old split Redo, Find, Cancel, junction tap, history, removal and restart')
    check_gestures()
    cancel_export(root, source)
    tap('Preview')
    tap('Use low-resolution proxies')
    locate('Proxy preview · 640 × 360', timeout=150)
    locate('Audio peaks near the playhead')
    measure('proxy dip')
    for t in (5, 6, 7):
        paused(t)
    tap('1 · FossEditChart.*')
    locate('Audio peaks near the playhead')
    play_to_end(12, sample_motion=motion)
    known = set()
    export(root, known)
    print('PASS: full-detail black dip from proxy preview, all original pictures and stereo clicks')

    tap('1 · FossEditChart.*')
    tap('Reverse')
    tap('Reverse piece')
    locate('Reversed', timeout=150)
    tap('Speed and freeze')
    tap('2×')
    tap('Apply')
    locate(r'0:00\.000 / 0:09\.000')
    locate(SHORT)
    tap('2 · FossEditChart.*')
    tap('Speed and freeze')
    tap(r'0\.5×')
    tap('Apply')
    locate(r'0:03\.000 / 0:15\.000')
    tap('Speed and freeze')
    tap('Freeze frame')
    locate(r'Hold for 0:02\.000')
    tap('Apply')
    locate('Clip 2 of 3')
    locate(r'1 / 2 · Dip to black · Shortened to 0:02\.000 from 0:04\.000')
    tap('Transition 2 / 3')
    tap('Dip to white')
    tap('2 s')
    tap('Apply')
    locate(r'2 / 3 · Dip to white · 0:02\.000')
    tap('Crop and rotate')
    scroll_to('1:1')
    scroll_to('Cyan')
    locate('Canvas: 720 × 720 · Rotation: 0°')
    tap('Apply')
    locate('No audio track')
    measure('two dips on a hold')
    for t in (2.5, 3.5, 4.5, 5.5):
        paused(t, square=True)
    tap('1 · FossEditChart.*')
    locate('Audio peaks near the playhead')
    play_to_end(17, sample_motion=hold_motion)
    export(root, known, square=True)
    if shell('sha256sum', DEVICE_MOVIE).split()[0] != original:
        raise RuntimeError('Source bytes changed')
    print('PASS: reverse, both speeds, freeze, adjacent dips, cyan background, separate MP4s and unchanged original')
