# Stage-1 privacy notice — test build

This describes the current source design, not a completed release privacy audit. The built APK's permissions are checked in CI; check `PROGRESS.md` for actual results. Finish the release policy/verification before stage 10 publication.

- Video import uses the system file picker with a local-only request and reads the selected content grant. No project/library indexing, analytics, account, cloud transcription or AI provider is implemented.
- The manifest declares no Internet permission. ExoPlayer and Transformer platform-diagnostics reporting are explicitly disabled. The app does not send videos, filenames or crash reports to a server.
- Media3's inherited network-state and wake-lock permissions are explicitly removed during manifest merging because stage 1 only previews/exports local files while visible. The built-APK permission allowlist remains a required CI gate, not just a source-manifest claim.
- Exports are new local files in `Movies/FossEdit`. Newer Android versions use app-owned MediaStore entries; Android 8–9 use a new local file after the required legacy write permission. The app never opens an input for writing or deletes an original.
- Temporary export data is stored in the app cache. Incomplete app-owned outputs are cleaned after cancellation/error where possible; on restart the app checks only its own temporary exports/pending MediaStore rows. A legacy local cleanup receipt is not a project save or user-history database.
- Uninstalling or clearing app data removes app-private temporary data. Completed public Movies files are not intentionally removed. There are no recovery-copy or backup features in this stage.
- Android app-data backup is disabled, with full-backup disabled on older versions and explicit cloud/device-transfer exclusions on Android 12+. This also addresses manufacturers where `allowBackup=false` alone does not stop device-to-device transfer. OEM/physical-device backup behavior is not tested; gallery/cloud services managing public Movies files are separate.
- **Metadata removal is not verified or promised yet.** Exports may retain identifying tags. Content itself can reveal faces, voices, visible text, places and identities. Existing gallery/cloud-backup apps may separately sync local media according to their own settings; FossEdit cannot control other apps.
- Choosing to put source on GitHub shares that source/docs and public build logs/artifacts with GitHub and, for a public repository, everyone. It must not include personal videos, passwords, tokens or private signing keys. Merely installing/using the app does not send media to GitHub.
- GitHub Actions generates a disposable debug signing key locally on the runner; only the signed APK/public certificate is distributed, never the private key. No release key or password is requested by this workflow.

For bug reports, share minimal non-sensitive text (Android version, step, safe error code). Do not attach media, logs with private content or credentials without separate review/consent.
