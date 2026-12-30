# Stable test updates — owner’s phone-only guide

**FossEdit (test)** uses `org.fossedit.app.debug`. Starting with the 2A workflow, the app must be signed by one long-lived **test-only** certificate. It must never be used for a production release. The future release uses a different application ID and a separate key and backup.

## Already set up

The private PKCS12 keystore and random password are in Termux private storage outside the project, under `~/.fossedit-test-signing/`. Only the two encrypted environment secrets `FOSSEDIT_TEST_STORE_B64` and `FOSSEDIT_TEST_PASSWORD` were provisioned in **Skyspeedy/FossEdit → Settings → Environments → fossedit-test**, restricted to branch `main`. The public [certificate fingerprint](tools/test-certificate.sha256) is safe to share. GitHub cannot show you the private values again. Do not copy the private directory into the repository, shared storage or a chat.

For this setup, the helper generated one PKCS12 identity with `keytool`, then checked its certificate against the public fingerprint before using `gh secret set` through private input. The signed APK is checked again against that fingerprint on every build. Missing credentials or a different signer must stop publication. No test secret is supplied to Gradle; only the dedicated signing step receives these two values. Only run reviewed `main` code, including the workflow itself, with this environment. A public fork must use its own identity.

## Back up now on the phone

1. Open **Termux**, not a chat or GitHub issue. If necessary install the tools with `pkg install python openjdk-17 gnupg gh`. If Termux does not have a shared Downloads shortcut, run `termux-setup-storage` and allow the requested Android access. The private signer stays inside Termux.
2. Run each line below. The backup command asks twice for a **new private backup passphrase**, at least 16 characters. Use a long unique phrase and keep it in a password manager separate from the encrypted backup. Typing is hidden. Do not put the phrase in a command, message or screenshot.

```sh
cd ~/FossEdit
python tools/test_signer.py check
python tools/test_signer.py backup ~/storage/downloads/FossEdit-test.gpg
python tools/test_signer.py verify-backup ~/storage/downloads/FossEdit-test.gpg
```

3. Enter that phrase privately again when verifying. Look for **Backup matches the pinned test certificate**. The helper encrypts both private files together, verifies a round trip and refuses to overwrite an existing backup. The verification checks the certificate without replacing the live signer.
4. Using the phone file manager, move **only `FossEdit-test.gpg`** to a private off-phone location such as a USB drive attached to the phone. Keep a second encrypted copy somewhere safe. Test that you can read the copy before removing the Downloads copy. Never upload this backup as an artifact or commit it.

Until you do this, losing or clearing Termux could lose the only owner-controlled copy. This backs up **signing material only**, not videos or projects.

## Restore or repair the same identity

On a replacement phone, install the tools above, grant Termux storage access, and put the encrypted backup into Downloads. Get the reviewed project with `pkg install git` and `git clone https://github.com/Skyspeedy/FossEdit.git ~/FossEdit` if needed. Once the signing setup is published, check that the public fingerprint in the checkout matches your trusted copy.

```sh
cd ~/FossEdit
python tools/test_signer.py restore ~/storage/downloads/FossEdit-test.gpg
python tools/test_signer.py check
```

Restore refuses to replace an existing private directory or accept a different certificate. If GitHub's two secrets are lost, use `gh auth login` in Termux for the owner account, then `python tools/test_signer.py provision` **only when you intend to re-upload these two encrypted secrets**. It checks the pinned signer, repository owner and branch restriction. This is not needed on each build. Never generate a replacement to repair an update; Android will refuse the new signature. If the private key and all usable copies are gone, compatible updates cannot be guaranteed.

## Installing an update

- **From stage 1 #3 to the first 2A test:** stage 1 used a disposable key. A one-time uninstall of that old test app may be required. Do this only before storing any projects in 2A. Public exports live in Movies/FossEdit.
- **After 2A:** install new signed APKs **over** the existing test app. Keep the same package, pinned signer and increasing version code. On a signature/version conflict, stop and check the build. **Do not uninstall or clear storage**: doing so deletes private project/history data and releases grants. New CI runs use the continuing `android-test.yml` run number; preserve its counter or raise the version base before changing workflows.
- Test one update with a throwaway project first: create edits, undo once, install the next signed version, reopen the project, then test redo and undo. Keep original files in place. No signing setup can prevent loss from uninstall, damaged storage or missing originals.
