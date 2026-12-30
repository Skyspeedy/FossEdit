#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Replace Gradle's disposable signature after building, before any distribution upload."""
import base64
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PIN = ROOT / 'tools/test-certificate.sha256'


def check_certificate(output, expected):
    found = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})\s*$', output, re.M)
    if not re.fullmatch('[a-f0-9]{64}', expected) or [x.lower() for x in found] != [expected]:
        raise ValueError('Unexpected signer')


def sign():
    os.umask(0o077)
    if (os.environ.get('GITHUB_REPOSITORY'), os.environ.get('GITHUB_REF'), os.environ.get('GITHUB_EVENT_NAME')) != (
            'Skyspeedy/FossEdit', 'refs/heads/main', 'workflow_dispatch'):
        sys.exit('Stable test signing requires manual dispatch on the owner’s main branch.')
    store = base64.b64decode(os.environ.pop('FOSSEDIT_TEST_STORE_B64'), validate=True)
    store_pass = os.environ.pop('FOSSEDIT_TEST_PASSWORD')
    if not store or not store_pass:
        raise ValueError('Missing test signer')
    apk = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'
    tool = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0/apksigner'
    with tempfile.TemporaryDirectory(dir=os.environ['RUNNER_TEMP']) as directory:
        key = Path(directory) / 'test.p12'
        key.write_bytes(store)
        # No private values in command arguments, runner outputs, Gradle or child diagnostics.
        subprocess.run([tool, 'sign', '--ks', key, '--ks-type', 'PKCS12', '--ks-key-alias', 'fossedit-test',
                        '--ks-pass', 'env:FOSSEDIT_TEST_PASSWORD', '--key-pass', 'env:FOSSEDIT_TEST_PASSWORD',
                        '--v4-signing-enabled', 'false', apk], check=True, capture_output=True,
                       env={**os.environ, 'FOSSEDIT_TEST_PASSWORD': store_pass})
    result = subprocess.run([tool, 'verify', '--print-certs', apk], capture_output=True, text=True, check=True)
    check_certificate(result.stdout, PIN.read_text().strip())
    print('PASS: signed test APK verifies with exactly the pinned test certificate.')


if __name__ == '__main__':
    try:
        sign()
    except (KeyError, ValueError, OSError, subprocess.CalledProcessError):
        sys.exit('Stable test signing failed. Check environment secrets and certificate pin. No APK published.')
