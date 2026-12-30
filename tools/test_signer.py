#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Owner-side Termux helper. Never accepts secrets on the command line or prints them."""
import argparse
import base64
import getpass
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
import warnings

REPO = 'Skyspeedy/FossEdit'
ENVIRONMENT = 'fossedit-test'
ALIAS = 'fossedit-test'
HOME = Path.home() / '.fossedit-test-signing'
PIN = Path(__file__).with_name('test-certificate.sha256')
STORE, PASSWORD = 'test.p12', 'test.pass'
NAMES = ('FOSSEDIT_TEST_STORE_B64', 'FOSSEDIT_TEST_PASSWORD')


def quiet(args, **kwargs):
    return subprocess.run(args, capture_output=True, check=True, **kwargs).stdout


def fingerprint(directory):
    certificate = quiet(['keytool', '-exportcert', '-storetype', 'PKCS12', '-alias', ALIAS,
                         '-keystore', directory / STORE, '-storepass:file', directory / PASSWORD])
    return hashlib.sha256(certificate).hexdigest()


def verify(directory):
    if fingerprint(directory) != PIN.read_text().strip():
        raise SystemExit('Wrong test certificate. Check the original backup; do not replace the signer.')


def create():
    if PIN.exists() or HOME.exists():
        raise SystemExit('Identity already established. Use check or restore; do not generate another signer.')
    with tempfile.TemporaryDirectory(dir=HOME.parent) as temp:
        work = Path(temp)
        (work / PASSWORD).write_text(secrets.token_hex(32) + '\n')
        quiet(['keytool', '-genkeypair', '-keystore', work / STORE, '-storetype', 'PKCS12',
               '-storepass:file', work / PASSWORD, '-alias', ALIAS, '-dname', 'CN=FossEdit Test',
               '-keyalg', 'RSA', '-keysize', '3072', '-validity', '15000', '-noprompt'])
        digest = fingerprint(work)
        work.rename(HOME)
    print('Private test signer created. Public certificate SHA-256:', digest)


def provision():
    verify(HOME)
    api = ['gh', 'api', '--hostname', 'github.com']
    endpoint = f'repos/{REPO}/environments/{ENVIRONMENT}'
    if json.loads(quiet(api + ['user']))['login'] != REPO.split('/')[0]:
        raise SystemExit('Unexpected GitHub account.')
    envs = json.loads(quiet(api + [f'repos/{REPO}/environments?per_page=100']))['environments']
    if not any(e['name'].lower() == ENVIRONMENT for e in envs):
        policy = {'deployment_branch_policy': {'protected_branches': False, 'custom_branch_policies': True}}
        quiet(api + ['-X', 'PUT', endpoint, '--input', '-'], input=json.dumps(policy).encode())
    policy = json.loads(quiet(api + [endpoint]))['deployment_branch_policy']
    if not policy or not policy['custom_branch_policies'] or policy['protected_branches']:
        raise SystemExit('Environment must restrict deployments to main. Check GitHub settings.')
    rules = endpoint + '/deployment-branch-policies'
    if json.loads(quiet(api + [rules]))['total_count'] == 0:
        quiet(api + ['-X', 'POST', rules, '-f', 'name=main', '-f', 'type=branch'])
    policies = json.loads(quiet(api + [rules]))
    if policies['total_count'] != 1 or [(p['name'], p['type']) for p in policies['branch_policies']] != [('main', 'branch')]:
        raise SystemExit('Not a main-only branch environment. No secret sent.')
    values = (base64.b64encode((HOME / STORE).read_bytes()), (HOME / PASSWORD).read_bytes().strip())
    for name, value in zip(NAMES, values):
        quiet(['gh', 'secret', 'set', name, '--repo', 'github.com/' + REPO, '--env', ENVIRONMENT], input=value)
    listed = json.loads(quiet(api + [endpoint + '/secrets']))['secrets']
    if not set(NAMES).issubset({s['name'] for s in listed}):
        raise SystemExit('Missing test secret. Retry provision with the same identity.')
    print('Verified main-only environment and both secret names. No workflow dispatched.')


def crypt(data, encrypt, phrase):
    # Separate private pipe for the passphrase. Plaintext backup data travels only in memory.
    read_fd, write_fd = os.pipe()
    try:
        with os.fdopen(write_fd, 'wb') as stream:
            stream.write(phrase.encode() + b'\n')
        args = ['gpg', '--no-options', '--batch', '--pinentry-mode', 'loopback', '--no-symkey-cache',
                '--passphrase-fd', str(read_fd), '--output', '-']
        args += ['--symmetric', '--cipher-algo', 'AES256'] if encrypt else ['--decrypt']
        return quiet(args, input=data, pass_fds=(read_fd,))
    finally:
        os.close(read_fd)


def backup(path):
    verify(HOME)
    phrase = getpass.getpass('New private backup passphrase (at least 16 characters): ')
    if not 16 <= len(phrase) <= 512 or getpass.getpass('Repeat passphrase: ') != phrase:
        raise SystemExit('Passphrase too short, too long or did not match.')
    raw = json.dumps({key: base64.b64encode((HOME / key).read_bytes()).decode() for key in (STORE, PASSWORD)}).encode()
    encrypted = crypt(raw, True, phrase)
    if crypt(encrypted, False, phrase) != raw:
        raise SystemExit('Encrypted backup verification failed.')
    with path.open('xb') as out:
        out.write(encrypted)
    print('Encrypted backup created and checked. Keep it off-device, separate from its passphrase.')


def restore(path, check_only):
    if not check_only and HOME.exists():
        raise SystemExit('Refusing to overwrite a local signer. Use verify-backup instead.')
    raw = crypt(path.read_bytes(), False, getpass.getpass('Backup passphrase: '))
    data = json.loads(raw)
    with tempfile.TemporaryDirectory(dir=HOME.parent) as temp:
        work = Path(temp)
        for key in (STORE, PASSWORD):
            (work / key).write_bytes(base64.b64decode(data[key], validate=True))
        verify(work)
        if not check_only:
            work.rename(HOME)
    print('Backup matches the pinned test certificate.' if check_only else 'Original signer restored and verified.')


if __name__ == '__main__':
    os.umask(0o077)
    # Refuse a terminal that cannot turn echo off instead of falling back to visible input.
    warnings.filterwarnings('error', category=getpass.GetPassWarning)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['create', 'provision', 'check', 'backup', 'verify-backup', 'restore'])
    parser.add_argument('file', nargs='?', type=Path)
    args = parser.parse_args()
    if os.environ.get('CI') or HOME.resolve().is_relative_to(Path(__file__).resolve().parents[1]):
        sys.exit('Use only in a private owner-side installation, outside CI.')
    try:
        if args.action == 'create':
            create()
        elif args.action == 'check':
            verify(HOME)
            print('Local signer matches the pinned test certificate.')
        elif args.action == 'provision':
            provision()
        elif not args.file or args.file.suffix != '.gpg' or not sys.stdin.isatty():
            sys.exit('Use an interactive Termux terminal and a .gpg backup filename.')
        elif args.action == 'backup':
            backup(args.file)
        else:
            restore(args.file, args.action == 'verify-backup')
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError, EOFError, getpass.GetPassWarning):
        sys.exit('Signing setup failed. Check tool access, login, backup and permissions. No private values displayed.')
