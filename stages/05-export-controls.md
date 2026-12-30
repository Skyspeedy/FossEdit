# Stage 5 — Export controls and post-proxy recovery copies

Read [RULES.md](../RULES.md). Extend stage-1 progress/cancel with background export/notifications. Recovery copies start only after working stage-4 proxies, as approved.

## Original stage requirement
5. Export resolution, frame rate, quality, background progress/cancel, lossless trim where possible, HDR handling

## Video details and quality sliders
- Show each file's original resolution, frame rate, bitrate, codec, size and length
- "Original" is visible and selected by default, for proxy and export settings separately
- Draggable sliders with marked suggested values, a reset to Original, and estimated size
- Warn that going above the original adds no real detail; disable unsupported values

## Export formats and privacy
- MP4 (H.264 or H.265 with AAC) first, as the default
- Show only combinations the device and app can produce; check Media3 limits and explain what needs extra tools

## Background long tasks
- Keep tasks running in the background, notify on completion or failure, and clean up partial files after cancel

Respect OS limits and report interruption/timeouts; never promise survival of force-stop or every process kill.

## Storage, backups and templates — recovery copies after proxies
- Optional last-resort recovery: if an original is missing, first try relinking, then offer a saved recovery copy
- Recovery choices: off, low-res (complete proxy) or full quality; show the storage cost
- Store recovery copies as protected app data, not in the system cache; only complete, verified files count
- "Free up space" never removes a recovery copy while its original is missing; otherwise ask separately
- Label recovered media and warn before exporting from a low-res copy
- Explain that uninstalling or clearing app data removes these copies, so this is not a backup

## Dependencies and boundaries

- Check actual device encoders, container/muxer support, profiles, resolution, frame rate and color handling. "Original" is a quality/settings default, not an unsupported promise of byte-identical export. Explain incompatible combinations; never silently lower selected quality or change HDR to SDR.
- HDR support is conditional on OS, hardware, codecs and effects. Android 8 compatibility does not imply HDR editing on Android 8. Preview/export color behavior must be checked, not assumed.
- Lossless trim is only required where possible. Check keyframe/codec/player constraints and whether supposedly trimmed footage remains in MP4 edit lists. Current Media3 docs explicitly warn about that privacy risk.
- Metadata viewing, default removal and output verification must be complete before the stage-10 early release; see stage 10. They apply to lossless paths too.
- General WebM/GIF/audio-only/conditional-MP3 export remains [last and optional](LAST-OPTIONAL.md). Stage 14 has an approved narrow M4A/WAV exception solely for caption preparation; it is not a general export-format feature.

## Planned stage gate

- **5A:** test details, independent Original defaults, sliders, supported output combinations, HDR and lossless limits. Test trimmed files in other players and preserve selected quality.
- **5B:** exercise background work, completion/failure notifications, cancellation, system timeouts and cleanup.
- **5C:** verify recovery completeness, protection, storage costs, missing-original relinking-first behavior, cleanup exclusions and low-res export warnings. Stage 4 proxy playback and full-detail export passed the Android 15 emulator gate; physical phone results are tracked separately.

Record results, commits and separate phone checklists under the [standing continuation instruction](../APPROVED-CHANGES.md).
