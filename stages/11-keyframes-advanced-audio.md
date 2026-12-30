# Stage 11 — Keyframes, advanced audio and speed curves

Read [RULES.md](../RULES.md). The advanced-audio section is allocated here because it must be after stage 10; this is an explicit planning allocation, not a new original stage number.

## Original stage requirement
11. Diamond keyframes: position, size, rotation, opacity

## Advanced audio and speed
- Noise reduction with adjustable strength (consider RNNoise; verify license and F-Droid fit)
- Enhance: EQ, compressor, loudness normalization and de-essing
- Volume boost with a limiter and clipping warning
- Speed curves for video and audio: draggable points, presets, smooth ramps
- Keep audio and video linked by default, with an option to unlink
- Keep-pitch toggle, or let pitch follow speed
- Voice and distortion effects: deep, high, robot, echo, reverb, radio/telephone, overdrive; adjustable strength
- Audio presets (voice, music, outdoor, custom) that can be saved and reused
- Before/after comparison; changes are non-destructive and preview must match export

## Dependencies and boundaries

Extend stage-6 basic speed and stage-7 audio/noise reduction; do not treat them as previously deferred. Keep keyframe/time-curve inputs typed, persistable and undoable. Recheck algorithm/dependency licenses and native/CPU/storage costs before selecting implementations.

## Planned stage gate

Test keyframe interpolation/editing, each audio processor, linked/unlinked time maps, smooth speed ramps, keep-pitch, clipping limits, presets and before/after comparison. Validate duration/A/V sync and preview/export consistency under low-memory/thermal load. Record results, commit and wait for the phone test.
