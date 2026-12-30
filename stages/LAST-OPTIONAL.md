# Last and optional — Extra export formats and camera-original check

Read [RULES.md](../RULES.md). These are deliberately outside stages 1–20 and must not be built ahead. Each chosen addition still needs a plan, approval, tests, commit and phone-test gate. Optional does not mean forgotten.

## Export formats and privacy
- Then WebM, GIF, and audio-only M4A or WAV; MP3 only with an F-Droid-compatible encoder

Use stage-5 capability checks and stage-10 metadata/verification on every new path. Container support also needs a usable encoder/muxer combination. The user has approved stage-14 M4A/WAV solely for caption preparation; this optional tail is still the home of general extra-format/audio-export UI. The caption exception is resolved, not awaiting another scope decision.

## Fun feature: "Does this look like the camera original?"
- Low priority. No model database or community needed
- Compare the file with a reference video the user knows is straight from the same camera, with similar settings
- On the current phone, also compare with the recording profiles Android reports (may not cover every camera app mode)
- Check the file itself: bitrate relative to resolution and frame rate, codec, and metadata naming an editor or re-encoder
- Report "matches", "differs" or "can't tell", with reasons; a difference is a hint, not proof of compression, and a match does not prove it is untouched
- Let users save a reference profile on-device for reuse
- Don't scrape or copy databases whose terms or license don't allow it

## Planned optional gate

Test each selected format's real device support, output correctness and privacy; check MP3 encoder licensing/F-Droid compatibility if chosen. Test reference/profile comparisons without implying forensic proof. Keep reference data on-device and ask before any sharing. Record limitations/results, commit and wait for the phone test.
