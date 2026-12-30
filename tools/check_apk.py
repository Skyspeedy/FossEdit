#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Run on the GitHub Android runner after building, before artifact upload."""
import os
import re
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from task_manifest import PERMISSIONS, valid_task_service

apk = Path(sys.argv[1]).resolve()
sdk = Path(os.environ["ANDROID_HOME"])
analyzer = sdk / "cmdline-tools/latest/bin/apkanalyzer"
result = subprocess.run([str(analyzer), "manifest", "print", str(apk)], text=True, capture_output=True, check=True)
manifest = ET.fromstring(result.stdout)
android = "{http://schemas.android.com/apk/res/android}"
assert manifest.get('package') == 'org.fossedit.app.debug', 'Test package ID changed'
build = int(os.environ.get('GITHUB_RUN_NUMBER', '0'))
assert int(manifest.get(android + 'versionCode')) == 20_000 + build, 'Unexpected test version'
declared = set()
assert not any(p.tag.startswith('uses-permission-') for p in manifest), 'Unexpected version-specific permission'
for permission in manifest.findall("uses-permission"):
    name = permission.get(android + "name", "")
    if name in PERMISSIONS:
        declared.add(name)
        continue
    if name == "android.permission.WRITE_EXTERNAL_STORAGE" and permission.get(android + "maxSdkVersion") == "28":
        continue
    if name == manifest.get("package", "") + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION":
        continue
    safe_name = name if re.fullmatch(r"android\.permission\.[A-Z_]+|org\.fossedit\.app(?:\.debug)?\.[A-Z_]+", name) else "<unrecognized permission name>"
    raise SystemExit(f"FAIL: APK has an unexpected permission: {safe_name}")
assert declared == PERMISSIONS, 'Task service permissions missing from APK'
assert manifest.find("uses-sdk").get(android + "minSdkVersion") == "26"
application = manifest.find("application")
assert valid_task_service(application, packaged=True), 'Unexpected task service configuration'
media = [p for p in application.findall('provider') if p.get(android + 'authorities') == manifest.get('package') + '.projectmedia']
assert len(media) == 1 and media[0].get(android + 'name') == 'org.fossedit.app.media.ProjectMediaProvider'
assert media[0].get(android + 'exported') == 'false' and media[0].get(android + 'grantUriPermissions', 'false') == 'false'
assert not media[0].findall('grant-uri-permission'), 'Project media grants must not be exported'
assert application.get(android + "allowBackup") == "false", "App backup must be disabled"
assert application.get(android + "fullBackupContent") == "false", "Legacy full backup must be disabled"
assert application.get(android + "dataExtractionRules"), "Explicit Android 12+ extraction rules required"
with zipfile.ZipFile(apk) as archive:
    names = archive.namelist()
    for required in ["assets/LICENSE", "assets/NOTICE.md", "assets/APACHE-2.0.txt"]:
        assert required in names, f"Missing license asset: {required}"
    assert "res/xml/data_extraction_rules.xml" in names, "Missing packaged extraction rules"
    for name in names:
        assert not re.fullmatch(r'project\.index|(?:clip|delta)-[0-9a-f-]{36}', Path(name).name), 'Private project record in APK'
        assert not name.lower().endswith((".keystore", ".jks", ".p12", ".pfx", ".pass", ".pem", ".key", ".mp4", ".mov", ".wav", ".m4a",
                                          ".fossedit", ".pending", ".part", ".tile", ".gpg")), "Forbidden APK payload"
print("PASS: built APK has the expected restricted permissions, Android 8 minimum and license assets; no video/private-key payload.")
