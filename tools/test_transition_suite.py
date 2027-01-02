# SPDX-License-Identifier: GPL-3.0-or-later
"""Touch ordering and cleanup checks for the disposable Android 15 suite."""
import struct
import unittest
from unittest.mock import patch

import timing_suite
import transition_suite


class LongPressDragChecks(unittest.TestCase):
    def run_drag(self, *, cancel=False, failure=None):
        events = []

        def observe(label, **kwargs):
            events.append(label)
            if label == failure:
                raise RuntimeError('Missing ' + label)

        with patch.object(transition_suite, "editor_focused", return_value=True), \
                patch.object(transition_suite, "shell", side_effect=lambda *args: events.append(args[2])), \
                patch.object(transition_suite, "locate", side_effect=observe), patch("builtins.print"):
            if failure:
                with self.assertRaisesRegex(RuntimeError, 'Missing ' + failure):
                    transition_suite.hold_drag(100, 800, 180, "held", "draft")
            else:
                transition_suite.hold_drag(100, 800, 180, "held", "draft", cancel=cancel)
        self.assertEqual(events[:2], ['DOWN', 'held'])
        if failure != 'held':
            self.assertEqual(events[-2], 'draft')
            self.assertEqual(set(events[2:-2]), {'MOVE'})
        return events

    def test_commit_uses_a_distinct_release_after_hold_and_motion(self):
        self.assertEqual(self.run_drag()[-1], 'UP')

    def test_interrupted_draft_ends_with_touch_cancel(self):
        self.assertEqual(self.run_drag(cancel=True)[-1], 'CANCEL')

    def test_missing_confirmation_cancels_without_committing(self):
        self.assertEqual(self.run_drag(failure='held'), ['DOWN', 'held', 'CANCEL'])
        self.assertEqual(self.run_drag(failure='draft')[-1], 'CANCEL')

    def test_roll_slider_observes_shortened_draft_before_release(self):
        events = []
        rows = [{'package': transition_suite.PACKAGE, 'content-desc': 'Roll cut 1 / 2',
                 'bounds': '[70,100][1010,160]', 'enabled': 'true'}]

        def locate(label, **kwargs):
            events.append(label)
            return rows

        with patch.object(transition_suite, 'locate', side_effect=locate), \
                patch.object(transition_suite, 'editor_focused', return_value=True), \
                patch.object(transition_suite, 'shell', side_effect=lambda *args: events.append(args[2:])), \
                patch('builtins.print'):
            transition_suite.roll_slider()
        self.assertEqual(events[:2], ['Roll cut 1 / 2', ('DOWN', 540, 130)])
        self.assertEqual(events[-3:], [('MOVE', 822, 130), transition_suite.SHORT, ('UP', 822, 130)])

    def test_roll_uses_the_duration_that_fits_the_right_piece(self):
        def check(clock, fitted, clip=2):
            labels = [f'Clip {clip} of 2', f'0:{clock} / 0:12.000',
                      f'1 / 2 · Dip to black · Shortened to 0:0{fitted} from 0:04.000']
            transition_suite.check_shortened([{'package': transition_suite.PACKAGE, 'text': s} for s in labels])

        with patch('builtins.print'):
            for sample in [('10.519', '1.400'), ('11.655', '0.300'), ('11.800', '0.200')]:
                check(*sample)
            for sample in [('11.801', '0.100'), ('11.655', '0.200'), ('11.655', '0.300', 1), ('06.000', '4.000')]:
                with self.assertRaises(RuntimeError):
                    check(*sample)
        self.assertNotRegex('1 / 2 · Dip to black · Shortened to 0:00.200 from 0:04.000', transition_suite.INACTIVE)

    def test_preview_seek_taps_the_requested_position(self):
        events = []
        rows = [{'package': transition_suite.PACKAGE, 'content-desc': 'Preview position',
                 'bounds': '[70,100][1010,160]', 'enabled': 'true'}]
        with patch.object(transition_suite, 'locate', return_value=rows), \
                patch.object(transition_suite, 'editor_focused', return_value=True), \
                patch.object(transition_suite, 'shell', side_effect=lambda *args: events.append(args)):
            transition_suite.seek_slider('Preview position', 5 / 12)
        self.assertEqual(events, [('input', 'tap', 462, 130)])


class PlaybackChecks(unittest.TestCase):
    def test_in_memory_player_centres_and_framebuffer_guards(self):
        image = bytearray(16 + 1080 * 2400 * 4)
        for width, fmt in ((357, 1), (634, 2)):
            struct.pack_into('<IIII', image, 0, 1080, 2400, fmt, 1)
            x = (1080 - width) // 2
            start = 16 + ((200 + 180) * 1080 + x + int(.105 * width)) * 4
            image[start:start + 4] = bytes([20, 40, 200, 255])
            rgb = timing_suite.raw_player(image, x, 200, width)
            self.assertEqual(len(rgb), 30000)
            self.assertEqual(tuple(rgb[15030:15033]), (20, 40, 200))
        struct.pack_into('<I', image, 8, 4)
        for invalid in [image, b'', image[:100]]:
            with self.assertRaises(RuntimeError):
                timing_suite.raw_player(invalid, 223, 200, 634)

    @staticmethod
    def sample(n, delay=.5, fade=None):
        t = n / 24
        opacity = transition_suite.fade(t, False) if fade is None else fade
        return t + delay, t + delay + .2, transition_suite.expected(n, opacity, False)

    def test_adjacent_reads_count_once_and_must_move_past_both_sides(self):
        a, b, c, d = [self.sample(n) for n in (112, 130, 164, 193)]
        with patch('builtins.print'):
            transition_suite.check_motion([a, b, c, self.sample(164, .8), d])
            transition_suite.check_motion([self.sample(120), self.sample(183), self.sample(199)])
            transition_suite.check_motion([self.sample(121), self.sample(168), self.sample(186), self.sample(199)])
            for sequence in ([a, b, c, c], [c, d], [a, d], [b, a, c, d], [a, b, c, self.sample(164, 1.4), d],
                             [a, b, self.sample(164, 3), d], [a, b, self.sample(164, fade=0), d]):
                with self.assertRaises(RuntimeError):
                    transition_suite.check_motion(sequence)

    def test_sampled_playback_still_requires_on_time_completion(self):
        with patch.object(timing_suite, 'tap'), patch.object(timing_suite, 'locate'), \
                patch.object(timing_suite.time, 'monotonic', side_effect=[0, 17.13]), patch('builtins.print'):
            with self.assertRaisesRegex(RuntimeError, 'duration'):
                timing_suite.play_to_end(12, sample_motion=lambda *_: None)

    def test_square_hold_requires_timed_black_to_white_progression(self):
        dark = transition_suite.expected(144, -.5, True)
        light = transition_suite.expected(144, .5, True)
        with patch.object(transition_suite, 'moving_samples', return_value=[(2.8, 3.2, dark),
                                                                             (3.4, 4.1, light)]), \
                patch.object(transition_suite, 'measure'), patch('builtins.print'):
            transition_suite.hold_motion([], 0)
        with patch.object(transition_suite, 'moving_samples', return_value=[(3.4, 4.0, light)]), \
                patch.object(transition_suite, 'measure'), patch('builtins.print'):
            with self.assertRaisesRegex(RuntimeError, 'progression'):
                transition_suite.hold_motion([], 0)


if __name__ == "__main__":
    unittest.main()
