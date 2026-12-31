# SPDX-License-Identifier: GPL-3.0-or-later
"""Touch ordering and cleanup checks for the disposable Android 15 suite."""
import unittest
from unittest.mock import patch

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


if __name__ == "__main__":
    unittest.main()
