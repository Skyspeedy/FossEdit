# SPDX-License-Identifier: GPL-3.0-or-later
"""Editor layout and signed-update checks with generated footage on a disposable emulator."""
import hashlib
import re
import subprocess as sp
import time
from device_update import (DEVICE_MOVIE, PACKAGE, SERIAL, adb, editor_focused, import_chart, install,
                           launch, locate, read_export, shell, tap, ui)
from framing_suite import rgb_frame
from reverse_suite import generate, verify_chart
from transition_suite import seek_slider


def rectangle(rows, label, width, height):
    for node in rows:
        if node.get('package') != PACKAGE or not any(re.fullmatch(label, node.get(attr, ''))
                                                    for attr in ('text', 'content-desc')):
            continue
        numbers = re.findall(r'-?\d+', node.get('bounds', ''))
        if len(numbers) != 4:
            continue
        left, top, right, bottom = map(int, numbers)
        if 0 <= left < right <= width and 0 <= top < bottom <= height:
            return left, top, right, bottom
    raise RuntimeError('Missing bounded editor control ' + label)


def assert_layout(rows, width, height, rtl=False):
    export = rectangle(rows, 'Export a new MP4', width, height)
    find = rectangle(rows, 'Find', width, height)
    projects = rectangle(rows, 'Projects', width, height)
    picture = rectangle(rows, 'Video preview', width, height)
    split = rectangle(rows, 'Split', width, height)
    if export[3] >= picture[3] or split[1] <= picture[1] or split[1] < height * .55:
        raise RuntimeError('Header, preview and tool tray are not separated')
    if min(export[2] - export[0], export[3] - export[1], find[2] - find[0], find[3] - find[1]) < 44:
        raise RuntimeError('Primary controls have undersized touch targets')
    if picture[2] - picture[0] < 60 or picture[3] - picture[1] < 32:
        raise RuntimeError('Preview collapsed under the controls')
    if abs((picture[2] - picture[0]) / (picture[3] - picture[1]) - 16 / 9) > .06:
        raise RuntimeError('Preview aspect ratio changed')
    if (projects[0] > find[0]) != rtl:
        raise RuntimeError('Header did not follow layout direction')
    return export, picture, split


def result_button(rows, label):
    for node in rows:
        if node.get('package') != PACKAGE or node.get('enabled') != 'true' or node.get('clickable') != 'true':
            continue
        if any(child.get('class') == 'android.widget.EditText' for child in node.iter('node')):
            continue
        if any(re.fullmatch(label, child.get('text', ''), re.I) for child in node.iter('node')):
            values = re.findall(r'-?\d+', node.get('bounds', ''))
            if len(values) == 4:
                left, top, right, bottom = map(int, values)
                if right > left and bottom > top:
                    return left, top, right, bottom
    return None


def find_tool(query, label):
    tap('Find')
    tap('Search here')
    shell('input', 'text', query)
    # Search results, the keyboard and the lazy-list reset can settle in different frames.
    # Observe a stable enabled parent button before injecting the tap.
    previous = None
    end = time.monotonic() + 25
    while time.monotonic() < end:
        rows = ui()
        current = result_button(rows, label)
        if current is not None and current == previous:
            left, top, right, bottom = current
            shell('input', 'tap', (left + right) // 2, (top + bottom) // 2)
            # A real selection dismisses the search window before exposing the destination.
            if not locate('Search here', timeout=3, required=False):
                return
            previous = None
        else:
            previous = current
        time.sleep(.3)
    raise RuntimeError('Search result did not open ' + label)


def seek(fraction, rtl=False):
    if not locate('Preview position', timeout=2, required=False):
        find_tool('seek', 'Preview position')
    rows = locate('Preview position', snapshot=True)
    # This suite also checks narrow screens, so it uses the measured track width.
    size = shell('wm', 'size').splitlines()[-1]
    width, height = map(int, re.search(r'(\d+)x(\d+)', size).groups())
    left, top, right, bottom = rectangle(rows, 'Preview position', width, height)
    amount = 1 - fraction if rtl else fraction
    shell('input', 'tap', round(left + amount * (right - left)), (top + bottom) // 2)


def picture_pixels(box):
    left, top, right, bottom = box
    image = sp.run(['adb', '-s', SERIAL, 'exec-out', 'screencap', '-p'], capture_output=True,
                   check=True, timeout=20).stdout
    pixels = rgb_frame(['-i', 'pipe:0'], f'crop={right-left}:{bottom-top}:{left}:{top},', image)
    if len(pixels) != 30000:
        raise RuntimeError('Incomplete synthetic preview image')
    return pixels


def check_blue_picture(box):
    pixels = picture_pixels(box)
    at = 3 * (50 * 100 + 10)
    red, green, blue = pixels[at:at + 3]
    if max(red, green) > 90 or blue < 165:
        raise RuntimeError('Preview failed to show the generated blue source')


def picture_diagnostics(box, width, height):
    # Only fixed labels and numeric measurements from the generated chart are logged.
    rows = ui()
    current = rectangle(rows, 'Video preview', width, height)
    print('Editor diagnostic: configured and current preview bounds:', box, current)
    for node in rows:
        if node.get('package') != PACKAGE:
            continue
        match = re.fullmatch(r'0:(\d{2})\.(\d{3}) / 0:12\.000', node.get('text', ''))
        if match:
            print('Editor diagnostic: generated playhead ms:', int(match[1]) * 1000 + int(match[2]))
    pixels = picture_pixels(current)
    offset = 3 * (50 * 100 + 10)
    print('Editor diagnostic: generated source patch RGB:', list(pixels[offset:offset + 3]))


def configure(width, height, font, rtl, number):
    shell('am', 'force-stop', PACKAGE)
    shell('wm', 'size', f'{width}x{height}')
    shell('wm', 'density', '160')
    shell('settings', 'put', 'system', 'font_scale', str(font))
    shell('settings', 'put', 'global', 'debug.force_rtl', '1' if rtl else '0')
    # Propagate direction without changing the system locale or requiring translated labels.
    shell('setprop', 'debug.force_rtl', '1' if rtl else '0')
    launch(number)
    locate('Play')
    if not editor_focused():
        raise RuntimeError('Editor lost focus after a display change')
    rows = locate('Split', snapshot=True)
    return assert_layout(rows, width, height, rtl)


def check_sound_sheet(number):
    find_tool('sound', 'Sound effects')
    locate('All sounds')
    locate('Censor beep')
    tap('Favorite Censor beep')
    tap('Favorites')
    locate('Censor beep')
    if locate('Whoosh', timeout=2, required=False):
        raise RuntimeError('Favorites filter retained an unselected sound')
    tap('Preview')
    time.sleep(1.2)
    if locate(r'Sound preview could not start\.', timeout=2, required=False):
        raise RuntimeError('Offline sound preview failed')
    tap('Recent')
    locate('Censor beep')
    tap('Preview')
    shell('input', 'keyevent', 'KEYCODE_HOME')
    time.sleep(.4)
    # The emulator contains only this test app and generated inputs. Never log private preferences.
    focus_dump = shell('dumpsys', 'audio').lower()
    if 'audio focus stack entries' not in focus_dump:
        raise RuntimeError('Missing system audio focus state')
    focus_stack = focus_dump.split('audio focus stack entries', 1)[1].split('external focus policy', 1)[0]
    if PACKAGE in focus_stack:
        raise RuntimeError('Sound preview retained focus after Home')
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    find_tool('sound', 'Sound effects')
    tap('Favorites')
    locate('Censor beep')
    tap('Recent')
    locate('Censor beep')
    tap('Close')
    print('PASS: offline preview, favorites and recents persist, and Home releases focus')


def check_editor(root, previous, number):
    source = import_chart(root, previous, '1280x720', generate=generate)
    original = hashlib.sha256(source.read_bytes()).hexdigest()
    verify_chart(source, [(0, 12, 1)])
    locate('Audio peaks near the playhead')
    seek_slider('Preview position', .5)
    locate(r'0:06\.000 / 0:12\.000')
    tap('Split')
    locate('Clip 2 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    install(root, number)
    shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
    tap('Redo')
    locate('Clip 1 of 2')
    tap('Undo')
    locate('Clip 1 of 1')
    tap('History')
    locate('Applied: 1 · Redo: 1 · Limit: 50')
    tap('Close')
    print('PASS: signed in-place update preserves the project and old Undo/Redo')

    # Test layout using actual accessibility bounds and source pixels at four display configurations.
    for width, height, font, rtl in [(360, 800, 1.0, False), (320, 568, 2.0, False),
                                     (800, 360, 1.0, False), (360, 800, 1.3, True)]:
        export, picture, split = configure(width, height, font, rtl, number)
        # Seek to zero from the prior saved midpoint, then sample a stable blue patch.
        seek(0, rtl)
        end = time.monotonic() + 5
        while True:
            time.sleep(.3)
            try:
                check_blue_picture(picture)
                break
            except RuntimeError:
                if time.monotonic() >= end:
                    picture_diagnostics(picture, width, height)
                    raise
        find_tool('trim', 'Trim')
        locate('Start of FossEditChart.*')
        locate('End of FossEditChart.*')
        tap('Close')
        if not locate('Clip 1 of 1', timeout=2, required=False):
            y = split[1] - 12
            shell('input', 'swipe', width-20, y, width-20, max(100, y-100), 320)
        locate('Clip 1 of 1')
        find_tool('split', 'Split')
        rows = locate('Split', snapshot=True)
        if rectangle(rows, 'Export a new MP4', width, height) != export:
            raise RuntimeError('Finding a tool moved the header')
        print('PASS: editor bounds, picture, trim sheet and search at', width, height, 'font', font, 'RTL', rtl)

    configure(360, 800, 1.0, False, number)
    check_sound_sheet(number)
    find_tool('trim', 'Trim')
    rows = locate('End of FossEditChart.*', snapshot=True)
    left, top, right, bottom = rectangle(rows, 'End of FossEditChart.*', 360, 800)
    # The full end bracket maps to source time. Snap the endpoint to the midpoint at six seconds.
    shell('input', 'swipe', right - 15, (top + bottom) // 2, (left + right) // 2, (top + bottom) // 2, 500)
    tap('Close')
    tap('History')
    locate('2 · Trim · Applied')
    tap('Close')
    tap('Undo')
    tap('Redo')
    locate('Clip 1 of 1')
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    tap('Undo')
    locate('Clip 1 of 1')
    seek(0)
    print('PASS: bracket trim, Undo/Redo and restart preserve edit history')

    # Explicit output scaling guarantees a new video encode without changing the preserved edit.
    find_tool('export settings', 'Export settings')
    tap('Suggested: 360 px')
    tap('Apply')
    known = set()
    frames, size, seconds = read_export(root, known, False)
    if size != (640, 360) or abs(seconds - 12) > .1 or len(frames) != 288:
        raise RuntimeError('Header export changed video length or size')
    verify_chart(root / 'output-1.mp4', [(0, 12, 1)])
    if shell('sha256sum', DEVICE_MOVIE).split()[0] != original:
        raise RuntimeError('Original generated source changed')
    print('PASS: header export retains all 288 pictures, stereo sync and unchanged source bytes')
