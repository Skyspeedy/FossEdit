#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Stage exactly the public debug distribution files; never copy a directory of build credentials."""
import hashlib
import os
from pathlib import Path
import shutil

root = Path(__file__).resolve().parents[1]
dist = root / "dist"
dist.mkdir(exist_ok=True)
apk = dist / "FossEdit-2B-test.apk"
shutil.copyfile(root / "app/build/outputs/apk/debug/app-debug.apk", apk)
(dist / "SHA256SUMS.txt").write_text(f"{hashlib.sha256(apk.read_bytes()).hexdigest()}  {apk.name}\n")
for file in ["LICENSE", "NOTICE.md"]:
    shutil.copyfile(root / file, dist / file)
shutil.copyfile(root / "licenses/APACHE-2.0.txt", dist / "APACHE-2.0.txt")
repo = os.environ["GITHUB_REPOSITORY"]
commit = os.environ["GITHUB_SHA"]
(dist / "SOURCE.txt").write_text(
    f"Corresponding source for this test APK: https://github.com/{repo}/tree/{commit}\n"
    "GPL-3.0-or-later; no warranty. This APK uses the stable TEST signer, not a release key.\n"
    "Phone steps: open PHONE-ONLY.md at the source link. Do not upload your videos or keys.\n"
)
print("Prepared only the debug APK, its checksum, license notices and exact corresponding-source link.")
