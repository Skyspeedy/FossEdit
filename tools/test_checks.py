#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline tests for preflight detection; synthetic strings below are not real credentials."""
import sys
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import patch

sys.dont_write_bytecode = True
import check_source
from task_manifest import ANDROID, valid_task_service


class SourceCheckTest(unittest.TestCase):
    def test_packaged_task_service_must_be_internal_and_limited_to_selected_types(self):
        app = ET.Element('application')
        service = ET.SubElement(app, 'service', {ANDROID + 'name': 'org.fossedit.app.TaskService',
                                ANDROID + 'exported': 'false', ANDROID + 'foregroundServiceType': '0x00002001'})
        self.assertTrue(valid_task_service(app, packaged=True))
        service.set(ANDROID + 'exported', 'true')
        self.assertFalse(valid_task_service(app, packaged=True))
        service.set(ANDROID + 'exported', 'false')
        for types in ['dataSync', 'dataSync|mediaProcessing|camera', '0x00002003', '']:
            service.set(ANDROID + 'foregroundServiceType', types)
            self.assertFalse(valid_task_service(app, packaged=True))
        service.set(ANDROID + 'foregroundServiceType', 'mediaProcessing|dataSync')
        self.assertTrue(valid_task_service(app, packaged=True))
        other = ET.SubElement(app, 'service', {ANDROID + 'name': 'org.fossedit.app.OtherService'})
        self.assertFalse(valid_task_service(app, packaged=True))
        app.remove(other)
        ET.SubElement(service, 'intent-filter')
        self.assertFalse(valid_task_service(app, packaged=True))

    def test_detects_synthetic_token(self):
        synthetic = "gh" + "p_" + "x" * 36
        self.assertIn("possible credential/private key", check_source.private_issues(synthetic))

    def test_detects_synthetic_private_key_header(self):
        synthetic = "-----BEGIN " + "PRIVATE KEY-----"
        self.assertIn("possible credential/private key", check_source.private_issues(synthetic))

    def test_detects_password_assignment(self):
        synthetic = "store" + "Password=synthetic-only"
        self.assertIn("possible credential/private key", check_source.private_issues(synthetic))

    def test_detects_contact_and_local_media_paths(self):
        for synthetic in ["someone" + "@" + "example.net", "/home" + "/example/video.mp4",
                          "/data/" + "data/example/video.mp4", "/storage/" + "emulated/0/video.mp4"]:
            self.assertTrue(check_source.private_issues(synthetic))

    def test_allows_public_source_url_and_no_reply_metadata(self):
        self.assertEqual([], check_source.private_issues("https://github.com/Skyspeedy/FossEdit"))
        self.assertEqual([], check_source.private_issues("123+example" + "@" + "users.noreply.github.com"))

    def test_fallback_includes_hidden_workflow_but_not_generated_build_output(self):
        with tempfile.TemporaryDirectory(prefix="fossedit-preflight-test-") as directory:
            root = Path(directory)
            (root / ".github/workflows").mkdir(parents=True)
            (root / ".github/workflows/test.yml").write_text("name: example\n")
            (root / "app/build").mkdir(parents=True)
            (root / "app/build/generated.txt").write_text("generated")
            with patch.object(check_source, "ROOT", root):
                self.assertEqual([root / ".github/workflows/test.yml"], check_source.source_files())

    def test_git_inventory_does_not_hide_force_tracked_generated_files(self):
        with tempfile.TemporaryDirectory(prefix="fossedit-git-audit-test-") as directory:
            root = Path(directory)
            subprocess.run(["git", "-c", "init.templateDir=", "init", "-q"], cwd=root, check=True, capture_output=True)
            (root / ".gitignore").write_text("build/\n")
            (root / "build").mkdir()
            forced = root / "build/tracked.txt"
            forced.write_text("generated")
            (root / "build/ignored.txt").write_text("ignored")
            subprocess.run(["git", "add", "-f", "--", "build/tracked.txt"], cwd=root, check=True, capture_output=True)
            with patch.object(check_source, "ROOT", root):
                self.assertEqual([root / ".gitignore", forced], check_source.source_files())


if __name__ == "__main__":
    unittest.main()
