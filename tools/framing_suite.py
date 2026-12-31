# SPDX-License-Identifier: GPL-3.0-or-later
"""Pixel checks for synthetic footage on the temporary Actions emulator. No image files in logs."""
import hashlib
import os
import re
import subprocess as sp
from device_update import (DEVICE_MOVIE, PACKAGE, REPO, SERIAL, editor_focused, import_chart, install, invoke,
                           launch, locate, read_export, shell, tap)


def generate(source, size):
    # An asymmetric pattern distinguishes rotation direction, mirrored texture axes and wrong cuts.
    assert size == '1280x720'
    chart = ('color=red:size=1280x720:rate=24,drawbox=x=320:y=0:w=320:h=720:c=lime:t=fill,'
             'drawbox=x=640:y=0:w=320:h=720:c=blue:t=fill,drawbox=x=960:y=0:w=320:h=720:c=yellow:t=fill,'
             'drawbox=x=0:y=540:w=1280:h=180:c=cyan:t=fill')
    invoke('ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', chart, '-f', 'lavfi', '-i', 'anullsrc=r=44100:cl=stereo',
           '-t', '8', '-threads', '2', '-c:v', 'libx264', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p',
           '-c:a', 'aac', '-movflags', '+faststart', source)


def rgb_frame(args, filters='', data=None):
    return sp.run(['ffmpeg', '-v', 'error', *args, '-vf', filters + 'scale=100:100:flags=area,format=rgb24',
                   '-frames:v', '1', '-threads', '1', '-f', 'rawvideo', '-'], input=data,
                  capture_output=True, timeout=30, check=True).stdout


def pattern(rgb, mode):
    if len(rgb) != 30000:
        raise RuntimeError('Could not read complete test picture')
    colours = {'R': (1, 0, 0), 'G': (0, 1, 0), 'B': (0, 0, 1), 'Y': (1, 1, 0), 'C': (0, 1, 1), 'W': (1, 1, 1)}
    samples = {
        'rotated': [(12, 50, 'C'), (32, 38, 'G'), (60, 12, 'R'), (60, 38, 'G'),
                    (60, 62, 'B'), (60, 88, 'Y'), (18, 25, 'C')],
        'fitted': [(8, 50, 'W'), (30, 50, 'W'), (39, 50, 'C'), (55, 12, 'R'), (55, 38, 'G'),
                   (55, 62, 'B'), (55, 88, 'Y'), (70, 50, 'W'), (92, 50, 'W')],
        'filled': [(5, 25, 'C'), (36, 75, 'C'), (60, 12, 'G'), (85, 75, 'B')],
        'landscape': [(12, 35, 'R'), (38, 35, 'G'), (62, 35, 'B'), (88, 35, 'Y'), (45, 72, 'C'),
                      (20, 10, 'W'), (70, 90, 'W')],
    }
    errors = []
    for i, (x, y, label) in enumerate(samples[mode]):
        offset = (100 * y + x) * 3
        if any(abs(value - bit * 255) > 85 for value, bit in zip(rgb[offset:offset + 3], colours[label])):
            errors.append(i)
    if errors:
        raise RuntimeError(f'Wrong {mode} test pattern at sample numbers {errors}')


def preview(mode, draft=False):
    # Never capture from a real device. Inspect the focused synthetic test window in memory only.
    if (os.getenv('GITHUB_ACTIONS'), os.getenv('GITHUB_REPOSITORY'), os.getenv('GITHUB_EVENT_NAME')) != (
            'true', REPO, 'workflow_dispatch') or not any(shell('getprop', name) == '1' for name in
                                                       ['ro.boot.qemu', 'ro.kernel.qemu']):
        raise RuntimeError('Expected disposable emulator')
    label = 'Framing preview at the playhead' if draft else 'Video preview'
    rows = locate('Framing preview at the playhead' if draft else 'Audio peaks near the playhead', snapshot=True)
    if not rows or rows[0].get('package') != PACKAGE:
        raise RuntimeError('Wrong foreground UI root')
    if not editor_focused():
        raise RuntimeError('Wrong foreground window')
    boxes = {n.get('content-desc') or n.get('text'): [int(v) for v in re.findall(r'\d+', n.get('bounds', ''))]
             for n in rows if n.get('package') == PACKAGE}
    if label in boxes:
        left, top, right, bottom = boxes[label]
        height = bottom - top
        centre = (left + right) // 2
    elif not draft and 'Play' in boxes:
        # Some Media3 versions remove the controller description from the player surface.
        height = 357  # 204 dp at the harness's 280 dpi
        centre = 540
        top = boxes['Play'][1] - 14 - height
    else:
        raise RuntimeError('Missing video region')
    if not 330 <= height <= 370 or abs(centre - 540) > 10 or top < 0:
        print('Test layout: height, horizontal centre, top:', height, centre, top)
        raise RuntimeError('Unexpected test layout')
    width = round(height * (9 / 16 if mode == 'rotated' else 1))
    image = sp.run(['adb', '-s', SERIAL, 'exec-out', 'screencap', '-p'], capture_output=True,
                   timeout=15, check=True).stdout
    pixels = rgb_frame(['-i', 'pipe:0'], f'crop={width}:{height}:{centre - width // 2}:{top},', image)
    try:
        pattern(pixels, mode)
    except RuntimeError:
        # Distinguish blank video from unexpected letterboxing without emitting any image data.
        chart = [i // 3 for i in range(0, len(pixels), 3) if max(pixels[i:i + 3]) - min(pixels[i:i + 3]) > 120]
        if chart:
            xs = [i % 100 for i in chart]
            print('Synthetic chart extent (%):', min(xs), chart[0] // 100, max(xs), chart[-1] // 100)
        else:
            print('Synthetic chart absent')
        raise
    print('PASS: synthetic', mode, 'draft' if draft else 'player', 'pixel geometry')


def scroll_to(label):
    if not tap(label, timeout=3, required=False):
        shell('input', 'swipe', 1025, 1900, 1025, 1150, 380)
        tap(label)


def verify_output(root, known, modes):
    frames, size, seconds = read_export(root, known, False)
    expected = {(1280, 720), (720, 1280)} if modes == ['rotated'] else {(720, 720)}
    if size not in expected or abs(seconds - len(modes) * 8) > .14 or len(frames) != 192 * len(modes):
        raise RuntimeError('MP4 dimensions, duration or decoded frame count did not match')
    path = root / f'output-{len(known)}.mp4'
    for i, mode in enumerate(modes):
        for n in [192 * i, 192 * i + 191]:
            pattern(rgb_frame(['-i', path], f'select=eq(n\\,{n}),'), mode)
    print('PASS: MP4 first and last frame of each cut match expected orientation and colours,',
          len(frames), 'frames, AAC decoded')


def check_framing(root, previous, number):
    source = import_chart(root, previous, '1280x720', generate=generate)
    original = hashlib.sha256(source.read_bytes()).hexdigest()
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
    tap('Find')
    tap('Search here')
    shell('input', 'text', 'crop')
    tap('Crop and rotate')
    tap('Rotate left')
    locate('Canvas: 720 × 1280 · Rotation: 270°')
    tap('Cancel')
    tap('Crop and rotate')
    locate('Canvas: 1280 × 720 · Rotation: 0°')
    tap('Rotate right')
    locate('Canvas: 720 × 1280 · Rotation: 90°')
    tap('Apply')
    print('PASS: update, Redo, Find, cancel and single-piece clockwise rotation')
    preview('rotated')
    known = set()
    verify_output(root, known, ['rotated'])

    tap('Crop and rotate')
    scroll_to('Crop top')
    locate('Crop top: 4[3-7]%')
    scroll_to('1:1')
    scroll_to('White')
    locate('Canvas: 720 × 720 · Rotation: 90°')
    preview('fitted', draft=True)
    tap('Apply')
    preview('fitted')
    tap('Crop and rotate')
    tap('Fill canvas')
    tap('Apply')
    preview('filled')
    tap('Undo')
    preview('fitted')
    shell('am', 'force-stop', PACKAGE)
    launch(number)
    preview('fitted')
    tap('Redo')
    preview('filled')
    tap('Undo')
    preview('fitted')
    print('PASS: crop, project aspect and background, fill and saved history through restart')

    tap('Duplicate')
    locate('Clip 2 of 2')
    tap('Crop and rotate')
    scroll_to('Reset this piece')
    locate('Canvas: 720 × 720 · Rotation: 0°')
    tap('Apply')
    preview('landscape')
    tap(r'1 · FossEditChart.*')
    locate('Clip 1 of 2')
    preview('fitted')
    tap('Join next')
    locate('Clip 1 of 1')
    tap('Preview')
    tap('Use low-resolution proxies')
    locate('Proxy preview · 640 × 360', timeout=150)
    preview('fitted')
    tap('Play')
    locate(r'0:16\.000 / 0:16\.000', timeout=75)
    locate('Play')
    preview('landscape')
    print('PASS: switched framing at playback cut between different edits of the same video with a proxy')
    tap('Crop and rotate')
    locate('Clip 1 · Piece 2 of 2')
    tap('Cancel')
    tap('Export settings')
    locate('Original file 1 of 1')
    locate('MP4 picture: 720 × 720')
    tap('Close')
    verify_output(root, known, ['fitted', 'landscape'])
    # Export recreates the player. Require a ready preview at the same saved boundary before replay.
    locate('Audio peaks near the playhead')
    locate(r'0:16\.000 / 0:16\.000')
    print('PASS: rebuilt the preview at the saved timeline end after export')
    tap('Play')
    tap('Pause')
    locate(r'0:0[0-7]\.\d{3} / 0:16\.000')
    preview('fitted')
    print('PASS: Play returned at the end, replay reached the first piece with its original framing')
    if shell('sha256sum', DEVICE_MOVIE).split()[0] != original:
        raise RuntimeError('Input bytes changed')
    print('PASS: two separate MP4s, proxy-independent edited output size, unchanged source')
