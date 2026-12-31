# Stage 20 — Final release and optional late mini game

Read [RULES.md](../RULES.md). Release compliance and maintenance are continuing responsibilities, not tasks postponed entirely until this stage.

## Original stage requirement
20. Final release: privacy policy, licenses, signed APKs, build instructions, bug reports

## Long tasks: progress and mini game
- Optional mini game during long tasks: original, tiny, offline, pausable and skippable, with no ads or purchases
- Keep progress visible during the game; a finished task must not be interrupted or delayed by it
- Keep the game very light; pause or disable it under "Reduce lag", low battery or overheating, and check that it does not noticeably slow tasks
- Add it after the progress system works; build the progress system from stage 1

## Dependencies and boundaries

- The optional mini game is allocated late because the original gives no numbered stage beyond "after the progress system works". It is not a stage-1 dependency, a release blocker if omitted, or permission to slow exports.
- Audit licensing/source/asset/model notices, F-Droid toolchain/dependency and anti-feature compatibility, privacy disclosures for optional network features, build/signing instructions, key handling and bug-report privacy.
- Signing must support update continuity and backup without committing secrets. F-Droid acceptance/signing policy is a separate distribution decision and cannot be guaranteed.
- Recheck the [release APK and update rules](10-early-release.md#release-apks-and-updates), including GitHub Releases, signer continuity, increasing `versionCode`, APK size comparisons and Obtainium instructions. Verify that F-Droid builds hide the optional update button. Repeat the [in-place upgrade test](10-early-release.md#upgrade-test-before-publication) from an older published release and record the results before publishing.
- After the numbered stages, the additional export formats and camera-original check remain [last and optional](LAST-OPTIONAL.md), not silently deleted.

## Planned stage gate

Run and record the supported-device/API/media test matrix, release builds, signing/update checks, documented source build and privacy/license review. Verify bug-report instructions and ask before publication. If the game is chosen, measure task time/resource use with and without it and test all pause/disable/completion conditions. Commit and wait for the final phone test before release approval.
