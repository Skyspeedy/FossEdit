# Stage 7 — Audio, sound effects and manual bleep

Read [RULES.md](../RULES.md).

## Original stage requirement
7. Music, sound effects, voiceover, extract audio, waveforms, volume, fades, ducking, noise reduction

## Sound effects and auto-bleep
- Bundled quick-access set, no searching or internet: censor beep, whoosh, pop, click, ding, buzzer, record scratch, drum roll, boom, applause, laugh
- Generate simple sounds in the app or use openly licensed (preferably CC0) recordings; keep credits
- Tap to preview; drag or insert at the playhead; volume and length controls; favorites and recently used
- Import my own sounds (including from video files)
- Optional, later: online search of openly licensed sound libraries, showing each license; check the service's API terms; off by default
- Don't bundle copyrighted meme, movie, game or TV sounds
- Manual bleep: select a range, replace its audio with a beep or silence

## Dependencies and boundaries

- Basic noise reduction belongs here; the detailed advanced-audio controls and algorithms are after stage 10, allocated to stage 11. Do not postpone all noise reduction until then.
- Grow stage-2 background waveform caching when waveforms exist. Share the same processing definitions for preview and export.
- Voiceover requires explicit microphone permission and safe recording/background behavior; originals remain untouched.
- The quick-access set must work offline without requiring a search. Shared search remains available separately.
- Online sound search is explicitly optional and later, not required for the initial stage-7 offline set. Ask before enabling it, verify each license and service terms, and retain local functionality without it.
- Auto-bleep requires captions/word timestamps and is retained in stage 15, not built here. Audio-only general export formats remain last/optional, subject to the explicit stage-14 chatbot-format conflict.

## Planned stage gate

Test recording/permission denial/interruption, extraction, waveform caching, mixing/ducking/fades, manual beep/silence timing, sound insertion/length/volume and A/V sync. Check every bundled asset's license/credits and preview/export agreement. Record results, commit and wait for the phone test.
