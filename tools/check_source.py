#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Read-only source/upload preflight. Reports filenames and issue classes, never secret values."""
from __future__ import annotations

import hashlib
import re
import subprocess
import sys
from pathlib import Path
import xml.etree.ElementTree as ET
from task_manifest import PERMISSIONS, valid_task_service

ROOT = Path(__file__).resolve().parents[1]
SKIP = {".git", ".gradle", ".kotlin", ".idea", "build", "__pycache__", "dist", "out"}
FORBIDDEN_EXTENSIONS = {
    ".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".asc", ".gpg", ".kdbx",
    ".apk", ".aab", ".apks", ".zip", ".password", ".pass", ".sqlite", ".db", ".fossedit", ".pending", ".part", ".tile",
    ".mp4", ".mov", ".m4v", ".mkv", ".webm", ".avi", ".3gp", ".wav", ".m4a", ".mp3",
    ".aac", ".flac", ".ogg", ".srt", ".vtt", ".jpg", ".jpeg", ".png", ".gif", ".heic",
}
SECRET_PATTERNS = [
    re.compile(r"gh[pousr]_[A-Za-z0-9]{30,}"),
    re.compile(r"github_pat_[A-Za-z0-9_]{40,}"),
    re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    re.compile(r"(?im)^\s*(?:storePassword|keyPassword|api[_-]?key|password|token)\s*[:=]\s*[\"']?[^#\s\"']+"),
]
PERSONAL_PATTERNS = [
    re.compile("/data/" + r"data/[^\s\"'<>]+"),
    re.compile("/storage/" + r"emulated/\d+/[^\s\"'<>]+"),
    re.compile("/home" + r"/[^/\s]+/[^\s\"'<>]+"),
    re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}"),
]
PUBLIC_EMAIL_DOMAINS = {"users.noreply.github.com", "fsf.org", "apache.org"}
ANDROID = "{http://schemas.android.com/apk/res/android}"
TOOLS = "{http://schemas.android.com/tools}"


def source_files() -> list[Path]:
    if (ROOT / ".git").exists():
        result = subprocess.run(
            ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z"],
            cwd=ROOT, capture_output=True, check=True,
        )
        # Unlike a directory skip, this also catches accidentally tracked generated/private files.
        return [ROOT / name for name in sorted(set(result.stdout.decode().split("\0")) - {""})]
    return sorted(p for p in ROOT.rglob("*") if (p.is_file() or p.is_symlink())
                  and not any(x in SKIP for x in p.relative_to(ROOT).parts))


def private_issues(text: str) -> list[str]:
    issues: list[str] = []
    if any(pattern.search(text) for pattern in SECRET_PATTERNS):
        issues.append("possible credential/private key")
    for pattern in PERSONAL_PATTERNS:
        for match in pattern.finditer(text):
            # License steward addresses and approved no-reply metadata are intentionally public.
            if "@" in match.group() and match.group().rsplit("@", 1)[-1] in PUBLIC_EMAIL_DOMAINS:
                continue
            issues.append("personal path/contact information requires review")
            break
    return issues


def main() -> int:
    problems: list[str] = []
    files = source_files()
    for path in files:
        relative = path.relative_to(ROOT).as_posix()
        if any(x in SKIP for x in path.relative_to(ROOT).parts):
            problems.append(f"{relative}: generated/tool state must not be uploaded")
        if path.is_symlink():
            problems.append(f"{relative}: symlink not allowed in source upload")
            continue
        if (path.suffix.lower() in FORBIDDEN_EXTENSIONS or path.name.startswith((".env", "credentials", "secrets"))
                or path.name in {"local.properties", "keystore.properties", "signing.properties", "project.index"}
                or re.fullmatch(r"(?:clip|delta)-[0-9a-f-]{36}", path.name)):
            problems.append(f"{relative}: private/generated/media file must not be uploaded")
            continue
        try:
            text = path.read_text(encoding="utf-8")
            if "\x00" in text:
                problems.append(f"{relative}: unexpected binary content")
                continue
        except (UnicodeError, OSError):
            problems.append(f"{relative}: unexpected binary/unreadable file")
            continue
        problems.extend(f"{relative}: {issue}" for issue in private_issues(text))
        if path.suffix == ".xml":
            try:
                ET.fromstring(text)
            except ET.ParseError:
                problems.append(f"{relative}: malformed XML")
        if path.suffix == ".md":
            for target in re.findall(r"\[[^\]]*\]\(([^)]+)\)", text):
                if not re.match(r"^[A-Za-z][A-Za-z0-9+.-]*:", target) and not target.startswith("#"):
                    if not (path.parent / target.split("#", 1)[0]).exists():
                        problems.append(f"{relative}: broken local Markdown link")

    snapshot = ROOT / "stages/SPEC-ORIGINAL.md"
    if hashlib.sha256(snapshot.read_bytes()).hexdigest() != "de105673ef7b81509bfcaadff2631a2715e9b046f05e6a47e856ec66daba1821":
        problems.append("Original specification snapshot changed")
    if [int(p.name[:2]) for p in sorted((ROOT / "stages").glob("[0-9][0-9]-*.md"))] != list(range(1, 21)):
        problems.append("Numbered stage inventory changed")
    manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
    permissions = [p for p in manifest.findall("uses-permission") if p.get(TOOLS + "node") != "remove"]
    removed = {p.get(ANDROID + "name") for p in manifest.findall("uses-permission") if p.get(TOOLS + "node") == "remove"}
    if removed != {"android.permission.ACCESS_NETWORK_STATE"}:
        problems.append("Inherited network-state permission must be explicitly removed")
    names = {p.get(ANDROID + 'name') for p in permissions}
    if any(p.tag.startswith('uses-permission-') for p in manifest):
        problems.append('Unexpected version-specific application permission')
    if names != PERMISSIONS | {'android.permission.WRITE_EXTERNAL_STORAGE'} or len(permissions) != len(names) or any(
            p.get(ANDROID + 'name') == 'android.permission.WRITE_EXTERNAL_STORAGE' and p.get(ANDROID + 'maxSdkVersion') != '28'
            for p in permissions):
        problems.append("Unexpected application permission")
    application = manifest.find("application")
    if application is None or not valid_task_service(application):
        problems.append('Task service must be private, local and limited to media processing and file transfers')
    providers = application.findall('provider') if application is not None else []
    if (len(providers) != 1 or providers[0].get(ANDROID + 'name') != '.media.ProjectMediaProvider'
            or providers[0].get(ANDROID + 'authorities') != '${applicationId}.projectmedia'
            or any(providers[0].get(ANDROID + attr) != 'false' for attr in ['exported', 'grantUriPermissions'])):
        problems.append('Project media must remain private and non-grantable')
    if application is None or application.get(ANDROID + "allowBackup") != "false" or application.get(ANDROID + "fullBackupContent") != "false" or application.get(ANDROID + "dataExtractionRules") != "@xml/data_extraction_rules":
        problems.append("Explicit no-backup application configuration required")
    rules = ET.parse(ROOT / "app/src/main/res/xml/data_extraction_rules.xml").getroot()
    domains = {"root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref"}
    for mode in ["cloud-backup", "device-transfer"]:
        section = rules.find(mode)
        if section is None or {node.get("domain") for node in section.findall("exclude") if node.get("path") == "."} != domains:
            problems.append("All app-data domains must be excluded from backup/transfer")
    workflows = ROOT / '.github/workflows'
    if {p.name for p in workflows.iterdir()} != {'android-test.yml', 'android-device.yml'}:
        problems.append('Unexpected workflow inventory')
    workflow = (workflows / 'android-test.yml').read_text()
    device = (workflows / 'android-device.yml').read_text()
    for recipe in [workflow, device]:
        if 'workflow_dispatch:' not in recipe or re.search(r'^\s*(push|pull_request|pull_request_target|schedule):', recipe, re.M):
            problems.append('Workflow must be manual-only')
        if re.findall(r'runs-on: (.*)', recipe) != ['ubuntu-24.04'] or 'self-hosted' in recipe:
            problems.append('Workflow must use only the standard GitHub runner')
        if "github.ref == 'refs/heads/main'" not in recipe or "github.repository == 'Skyspeedy/FossEdit'" not in recipe:
            problems.append('Workflow limited to owner main branch')
    if (any(x in device for x in ('secrets.', 'environment:', 'upload-artifact', ': write', 'sign_test_apk.py'))
            or 'actions: read' not in device or 'contents: read' not in device
            or device.count('github.token') != 1 or 'inputs.confirm_device_test' not in device):
        problems.append('Device checks must only read existing artifacts, without signing or uploads')
    signing_steps = [step for step in workflow.split('      - name: ') if 'secrets.' in step]
    if ('environment: fossedit-test' not in workflow or "github.ref == 'refs/heads/main'" not in workflow
            or len(signing_steps) != 1 or 'run: python3 tools/sign_test_apk.py' not in signing_steps[0]
            or sorted(re.findall(r'secrets\.(\w+)', workflow)) != ['FOSSEDIT_TEST_PASSWORD', 'FOSSEDIT_TEST_STORE_B64']
            or not re.fullmatch(r'[0-9a-f]{64}', (ROOT / 'tools/test-certificate.sha256').read_text().strip())):
        problems.append('Test secrets must be confined to the main-only pinned signing step')
    for pin in re.findall(r"uses:\s*([^\s#]+)", workflow + '\n' + device):
        if not re.fullmatch(r"[^@]+@[a-f0-9]{40}", pin):
            problems.append("A workflow action is not pinned to a full commit")
    if problems:
        for problem in sorted(set(problems)):
            print("FAIL:", problem)
        return 1
    print(f"PASS: {len(files)} source files checked; no detected credentials, personal paths/contact data, media or binaries.")
    print("PASS: XML, local links, historical spec hash, stage inventory and manual standard-runner workflow checks.")
    print("Heuristic scan only: review the exact Git upload file list before pushing.")
    tree = hashlib.sha256()
    for path in files:
        tree.update(path.relative_to(ROOT).as_posix().encode() + b"\0")
        tree.update(hashlib.sha256(path.read_bytes()).digest())
    print("Source file-list/content SHA-256:", tree.hexdigest())
    return 0


if __name__ == "__main__":
    sys.exit(main())
