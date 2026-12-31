# Stage 10 — Early public release

Read [RULES.md](../RULES.md). Everything below must be complete before publishing this release, not added afterward.

## Original stage requirement
10. Early public release

## Settings and search (design from the start)
- A "Reduce lag" master toggle, expandable into separate sub-toggles for each performance option; show a mixed state when only some are on
- Turning it off restores the user's previous settings

## Storage, backups and templates
- Add a short, skippable first-time tutorial

## Export formats and privacy
- "Remove private metadata", on by default: location, recording date, device make/model, author, comments and other identifying tags
- Offer view-before-export and keep/remove choices; preserve what's needed for correct playback, such as rotation and color information
- Apply it to every export path, including lossless trim, thumbnails, audio and review packages
- Verify the exported file and warn if anything could not be removed
- Warn that this does not hide faces, voices, visible text or other details in the content, or a revealing file name

## Release APKs and updates

These requirements start with the first public release and apply to each later release.

- Publish complete, signed APKs on [GitHub Releases](https://github.com/Skyspeedy/FossEdit/releases). Keep the same application ID and release signing key, separate from the test signer. Increase `versionCode` with every release so Android can update the installed app in place.
- Do not build a self-installing updater or distribute patch updates. Document how to install a full APK over the existing app from a phone, and describe [Obtainium](https://github.com/ImranR98/Obtainium) as an optional way to follow GitHub Releases.
- Compare download sizes against a universal APK. Publish separate, individually installable APKs by processor architecture (ABI) only if the savings are meaningful. If so, label each APK and explain how to choose the right one.
- If included, the **Check for updates** button only opens the GitHub Releases page in the browser. Hide it in F-Droid builds.

### Upgrade test before publication

Create and edit projects in an older release, then install the candidate over it **without uninstalling or clearing storage**. Verify that all projects reopen with their edits, Undo/Redo, linked media access and private copies intact. Reboot, reopen and export. Record both versions and the results using the [project upgrade checks](../PROJECT-FORMAT.md#future-update-gate). For the first release, rehearse with an earlier release-signed candidate with a lower `versionCode`.

## Dependencies and boundaries

- The working name must be checked for availability before this first public release. Do not claim the name is cleared by this split.
- Reduce lag builds on the performance settings introduced in stage 2; preserve previous user settings accurately across mixed states and restarts.
- Privacy applies to every path that exists, including non-video output; future thumbnail/audio/review paths must inherit it when added. Check what output actually contains, not only which input fields were ignored.
- **User-approved mandatory pre-release gate:** finish licensing/source/dependency/asset notices and anti-feature review, truthful privacy policy/disclosures and export metadata behavior, and release signing/update/key-backup basics before publishing this early release. Provide a usable source/build/install/support route. Stage 20 is the final audit, not the first implementation of these basics. Never commit or upload private signing keys.
- GitHub distribution and F-Droid inclusion are separate. Admission and timing are subject to F-Droid's current policy/review, not guaranteed by a successful Actions build.

## Planned stage gate

Audit all implemented features on the phone, default-on metadata removal and failure warnings on all existing export paths, tutorial skip behavior and Reduce lag restoration. Recheck the name and licensing, signing plan, source/build instructions and distribution claims. Ask before uploads/publication. Record results, commit and wait for the phone test.
