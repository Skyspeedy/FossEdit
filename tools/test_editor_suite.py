# SPDX-License-Identifier: GPL-3.0-or-later
"""Checks that the synthetic editor suite rejects missing, clipped and reversed layouts."""
import unittest
import xml.etree.ElementTree as ET
from editor_suite import assert_layout, rectangle, result_button
from device_update import PACKAGE


class EditorLayoutChecks(unittest.TestCase):
    @staticmethod
    def rows(width=360, height=800, rtl=False):
        boxes = [('Export a new MP4', (8 if rtl else width-88, 30, 88 if rtl else width-8, 78)),
                 ('Find', (88 if rtl else width-136, 30, 136 if rtl else width-88, 78)),
                 ('Projects', (width-56 if rtl else 8, 30, width-8 if rtl else 56, 78)),
                 ('Video preview', (20, 100, 340, 280)), ('Split', (8, height-100, 84, height-24))]
        return [{'package': PACKAGE, 'content-desc': label, 'bounds': f'[{l},{t}][{r},{b}]'}
                for label, (l, t, r, b) in boxes]

    def test_primary_regions_and_layout_direction(self):
        for rtl in (False, True):
            assert_layout(self.rows(rtl=rtl), 360, 800, rtl)
            with self.assertRaises(RuntimeError):
                assert_layout(self.rows(rtl=rtl), 360, 800, not rtl)

    def test_missing_regions_outside_the_screen_and_collapsed_preview_fail(self):
        valid = self.rows()
        for index in range(len(valid)):
            with self.assertRaises(RuntimeError):
                assert_layout(valid[:index] + valid[index+1:], 360, 800)
        for bounds in ('[-1,100][340,280]', '[20,100][400,280]', '[20,100][340,100]', '[20,100][340,110]'):
            rows = self.rows()
            rows[3]['bounds'] = bounds
            with self.assertRaises(RuntimeError):
                assert_layout(rows, 360, 800)

    def test_primary_actions_and_tray_have_visible_space(self):
        for index, bounds in [(0, '[272,30][352,50]'), (1, '[224,30][246,78]'), (4, '[8,150][84,226]')]:
            rows = self.rows()
            rows[index]['bounds'] = bounds
            with self.assertRaises(RuntimeError):
                assert_layout(rows, 360, 800)

    def test_result_taps_use_the_enabled_parent_button(self):
        node = ET.fromstring('<node package="'+PACKAGE+'" enabled="true" clickable="true" bounds="[16,230][344,298]">'
                             '<node text="Trim" bounds="[28,240][59,260]"/></node>')
        field = ET.fromstring('<node package="'+PACKAGE+'" enabled="true" clickable="true" bounds="[16,100][344,180]">'
                              '<node class="android.widget.EditText" text="trim"/></node>')
        self.assertEqual(result_button([field, node], 'Trim'), (16, 230, 344, 298))
        self.assertIsNone(result_button([field], 'Trim'))
        node.set('enabled', 'false')
        self.assertIsNone(result_button([node], 'Trim'))
        node.set('enabled', 'true')
        node.set('package', 'other')
        self.assertIsNone(result_button([node], 'Trim'))

    def test_other_apps_and_malformed_bounds_do_not_satisfy_checks(self):
        for change in ({'package': 'other'}, {'bounds': 'invalid'}, {'bounds': '[0,0][0,0]'}):
            rows = self.rows()
            rows[0].update(change)
            with self.assertRaises(RuntimeError):
                rectangle(rows, 'Export a new MP4', 360, 800)


if __name__ == '__main__':
    unittest.main()
