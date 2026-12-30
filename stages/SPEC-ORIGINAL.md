# Android Video Editor: Project Spec

Build a public, open-source Android video editor from scratch. I'm a beginner.

- App name: FossEdit (working name; verify availability before first release)
- My computer: [Windows / Mac / Linux / none]

## Goals
- Free; no ads, tracking, watermark or paywalls
- On-device by default; online features optional
- Android 8+, including low-end phones
- GitHub and F-Droid; GPL-3.0-or-later
- Touch-friendly, dark mode, accessible, translatable, right-to-left text

## Tech
Kotlin, Jetpack Compose, Media3 Transformer, whisper.cpp; F-Droid-compatible tools only. Check current official docs.

## Architecture (from the start)
Every editing feature is a named action with typed inputs, used by both buttons and the AI.

## Stages
1. Import, preview, export
2. Timeline: trim, split, join, long-press reorder, duplicate, delete, zoom, snapping, undo/redo
3. Autosave, projects, thumbnail cache, safe cache clearing
4. Low-res proxies; export from originals
5. Export resolution, frame rate, quality, background progress/cancel, lossless trim where possible, HDR handling
6. Crop, rotate, speed, reverse, freeze frame, aspect ratio, backgrounds, transitions
7. Music, sound effects, voiceover, extract audio, waveforms, volume, fades, ducking, noise reduction
8. Draggable, timed text, image, video overlays
9. Text styles: openly licensed and imported fonts, size, color, gradient, outline, shadow, background, spacing, alignment, emoji, animations, saved presets
10. Early public release
11. Diamond keyframes: position, size, rotation, opacity
12. Color adjustments, filters, LUT import, masks, blend modes; zoom, shake, glitch, VHS; presets
13. Editable captions: caption styles, word-by-word highlight, SRT import/export, burn-in
14. Caption sources:
    - On-device (default): Tiny/Base/Small, download, delete, speed test, recommendation
    - My computer: whisper.cpp server
    - APIs: separate adapters, starting with Groq, OpenAI, ElevenLabs; require timestamps; no hard-coded model names; show charges
    - Chatbot copy-paste: export M4A (WAV backup) in parts under 10 minutes; Copy button for the prompt below; import replies, add offsets, check errors, preview, offer on-device timing correction
      > Transcribe this audio in its original language. Reply only with valid SRT, using HH:MM:SS,mmm timestamps from the file's start. Short captions. Don't invent words.
    - "Help me choose": suggest on-device Base, Gemini, Groq or own computer, with privacy, cost, limits, setup links and last-checked date
15. Green screen, on-device background removal
16. Import finished videos: extract audio and subtitles, detect cuts, save frames
17. Experimental: burned-in text to editable layers (OCR, background fill, preview)
18. Thumbnail maker: frames/photos, size presets, crop, color, filters, layers, text styles, stickers, drawing, background removal, PNG/JPEG
19. Optional AI assistant: tools generated from actions, editable instructions, user's provider, off by default. Show plan, require approval, one-tap undo
20. Final release: privacy policy, licenses, signed APKs, build instructions, bug reports

## Build order for the extra sections below
The numbered stages set the order. Fit the sections below into them like this, and don't build ahead:
- From stage 1: performance basics, shared search/sorting component (grows with each screen)
- Stage 2: persistent undo/redo
- Stage 3: storage choices, project backup and relinking
- Stage 5: video details, quality sliders, export formats (MP4 first)
- Before the stage 10 early release: metadata removal, "Reduce lag" toggle, first-time tutorial
- After stage 10: advanced audio and speed curves
- After stage 12: templates and sharing for review
- After stage 14: AI search
- Last and optional: extra export formats, camera-original check

## Performance (apply from stage 1)
- Adjustable preview resolution and frame rate
- Background caching of thumbnails and waveforms
- Optional pre-render of heavy sections; refresh stale caches after edits
- Hardware decoding/encoding and GPU effects, with fallbacks
- Load only what's near the playhead; release unused memory
- No heavy work on the UI thread; avoid needless redraws
- Pause proxy and caption jobs during playback
- Auto mode: choose settings from RAM, codec support, free storage and a short speed test, not a list of phone models
- Lower preview load if frames drop or the phone overheats; I can override every setting
- Check cache size against free storage
- Measure lag, memory and dropped frames before and after changes
- Exports keep the quality I selected

## Settings and search (design from the start)
- A "Reduce lag" master toggle, expandable into separate sub-toggles for each performance option; show a mixed state when only some are on
- Turning it off restores the user's previous settings
- Search is available on every screen and in every list and picker: projects, media, clips, captions, text, fonts, stickers, audio, effects, filters, transitions, presets, models, providers, thumbnail maker, tools, settings and help
- Search the current screen first, with an option to search the whole app
- Use one shared search and sorting component, so behavior is the same everywhere and new screens include it
- Sort every list A to Z or by last used; keep usage history on-device, with a clear button
- Offline search with typo tolerance, related words and translated names (for example, "cut" finds Trim and Split; "green screen" finds Chroma key)
- Keep search names and related words with each named action, so new features are searchable
- Results open the tool or setting directly
- Optional AI search for plain-language requests, using the user's AI provider; off by default, only suggests existing actions, and works without it

## Storage, backups and templates
- Projects save edit instructions and links to originals, never altering the originals
- Let the user choose per project: link to originals (saves space) or keep a copy inside the project (safer, uses more space)
- "Free up space" removes only files that can be rebuilt (proxies, thumbnails, pre-renders), showing the size first
- Optional last-resort recovery: if an original is missing, first try relinking, then offer a saved recovery copy
- Recovery choices: off, low-res (complete proxy) or full quality; show the storage cost
- Store recovery copies as protected app data, not in the system cache; only complete, verified files count
- "Free up space" never removes a recovery copy while its original is missing; otherwise ask separately
- Label recovered media and warn before exporting from a low-res copy
- Explain that uninstalling or clearing app data removes these copies, so this is not a backup
- Project backup and restore, with relinking of moved or missing media; do not expect zipping to shrink videos much
- Templates: small, shareable, versioned files with edits, timing and styles, but no personal media or file paths
- Apply a template to another video; if the length differs, offer to trim, stretch timing or keep start/end anchors, then preview
- Leave speech captions out of templates by default
- Include only fonts, stickers and sounds whose licenses allow sharing; report missing ones and offer replacements
- Validate imported templates and treat them as untrusted files
- Add a short, skippable first-time tutorial
- When a video is longer than a template, offer "Cut to template length", apply it straight away with a preview, and let me move the cut points or undo; never change the original

## Sharing for review (no server; share files with any app)
- Share as a template (edits only) or as a review package (project plus an optional low-res preview video, or full media if chosen)
- Show exactly which files will be shared and ask first; exclude API keys, file paths and usage history
- Reviewers can add timestamped comments and suggest edits
- Returned suggestions never overwrite my project: show the changes, preview them, and let me accept or reject each one
- Handle version mismatches and missing media or fonts
- "I already have the video": open a shared edit, pick my own copy of the original, check duration and file fingerprint (warn if different, but allow), then apply the edits as adjustable layers with preview
- Sharing needs no account, hosting or paid service: export a file and send it with any app

## Persistent undo and redo
- Keep undo/redo after the app is closed, restarted or crashes
- Save only each change (before and after values), never a copy of the video or a full project each time
- Treat history as project data, not cache: "Free up space" must not delete it
- Show a readable history list; configurable limit and a clear-history button
- Keep deleted clips recoverable while they remain in history (originals are never deleted)
- Don't include history in shared files unless I choose to

## Video details and quality sliders
- Show each file's original resolution, frame rate, bitrate, codec, size and length
- "Original" is visible and selected by default, for proxy and export settings separately
- Draggable sliders with marked suggested values, a reset to Original, and estimated size
- Warn that going above the original adds no real detail; disable unsupported values

## Fun feature: "Does this look like the camera original?"
- Low priority. No model database or community needed
- Compare the file with a reference video the user knows is straight from the same camera, with similar settings
- On the current phone, also compare with the recording profiles Android reports (may not cover every camera app mode)
- Check the file itself: bitrate relative to resolution and frame rate, codec, and metadata naming an editor or re-encoder
- Report "matches", "differs" or "can't tell", with reasons; a difference is a hint, not proof of compression, and a match does not prove it is untouched
- Let users save a reference profile on-device for reuse
- Don't scrape or copy databases whose terms or license don't allow it

## Export formats and privacy
- MP4 (H.264 or H.265 with AAC) first, as the default
- Then WebM, GIF, and audio-only M4A or WAV; MP3 only with an F-Droid-compatible encoder
- Show only combinations the device and app can produce; check Media3 limits and explain what needs extra tools
- "Remove private metadata", on by default: location, recording date, device make/model, author, comments and other identifying tags
- Offer view-before-export and keep/remove choices; preserve what's needed for correct playback, such as rotation and color information
- Apply it to every export path, including lossless trim, thumbnails, audio and review packages
- Verify the exported file and warn if anything could not be removed
- Warn that this does not hide faces, voices, visible text or other details in the content, or a revealing file name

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

## Downloadable and importable content (after stage 12)
- One content library for effects, transitions, filters, LUTs, fonts, stickers, sounds, music, text styles, caption styles, templates and models
- Build first: import files downloaded elsewhere, with "Open with" and share support: overlay videos (light leaks, grain, green screen), .cube LUTs, TTF/OTF fonts, PNG/WebP/GIF stickers, audio, GLSL transitions, and our template/pack files
- Optional, later: in-app downloads from a link or openly licensed sources (for example GL Transitions, openly licensed fonts). No server of our own
- Show source, author, license and size before downloading; check the license of each item and keep required credits
- Preview, update, delete, search and sort; works offline after download; bundle a small starter set
- Never download automatically
- Treat downloads and shared packs as untrusted: validate format and size, block unsafe paths, never run arbitrary code, and limit and time-check shaders so a bad one can't crash the app
- Define a simple versioned pack format so people can make their own
- Keep downloadable content F-Droid-compatible

## AI assistant: modular instructions
- Keep a short core instruction file (safety, approval, output format) plus separate files per area: timeline, text, audio, captions, effects, export, conversion
- Keep an index with a one-line description of each; load only the core, the index and the modules and action definitions needed for the request
- Load more if needed; ask when the request is unclear; validate actions against typed inputs
- Show which modules were used (for debugging)

## Converting incompatible files
- Use built-in converters first, without AI (media formats, LUT variants, subtitles, images, audio)
- Optionally, AI can adapt open text formats such as shaders from other systems or template files
- Never overwrite the original; validate, preview and ask before adding the result
- Ask before sending a file to an online AI
- Don't bypass encryption or copy protection; refuse conversion when the license forbids it; say when something can't be converted

## Timeline handles and effect scope
- (Stage 2) Selecting a segment shows draggable bracket handles to shorten it or restore/extend it, limited to the source footage
- (Stage 2) Between clips is a junction button: tap to add or edit a transition (stage 6)
- (Stage 2) Long-press and drag the junction to move the cut: one clip lengthens as the other shortens, total length unchanged, limited by available footage
- Keep these separate from long-press on a clip (reorder); use large touch targets, haptic feedback, a time readout, preview frames, snapping and undo
- Handle transitions that no longer fit after a cut moves
- (Stage 12) Every effect, filter and adjustment has a scope: selected segment, custom time range or entire video
- Show the scope clearly and let it be changed later; global effects include new clips; define and show the order when segment and global effects stack

## Long tasks: progress and mini game
- Every long task (import, export, proxies, captions, model downloads, AI, conversion, backup, restore) uses one shared progress component
- Show a progress bar, percentage, current step, estimated time left when reliable, and cancel where safe
- Never fake progress: if the amount is unknown (for example, waiting for an online AI), show an animated bar with elapsed time and the current step
- Keep tasks running in the background, notify on completion or failure, and clean up partial files after cancel
- Optional mini game during long tasks: original, tiny, offline, pausable and skippable, with no ads or purchases
- Keep progress visible during the game; a finished task must not be interrupted or delayed by it
- Keep the game very light; pause or disable it under "Reduce lag", low battery or overheating, and check that it does not noticeably slow tasks
- Add it after the progress system works; build the progress system from stage 1

## Sound effects and auto-bleep
- Bundled quick-access set, no searching or internet: censor beep, whoosh, pop, click, ding, buzzer, record scratch, drum roll, boom, applause, laugh
- Generate simple sounds in the app or use openly licensed (preferably CC0) recordings; keep credits
- Tap to preview; drag or insert at the playhead; volume and length controls; favorites and recently used
- Import my own sounds (including from video files)
- Optional, later: online search of openly licensed sound libraries, showing each license; check the service's API terms; off by default
- Don't bundle copyrighted meme, movie, game or TV sounds
- Manual bleep: select a range, replace its audio with a beep or silence
- Auto-bleep (after captions): use word timestamps and an editable word list per language, show matches for review before applying, allow small timing adjustments, and optionally mask the word in captions

## Rules
- Show the plan and wait for my OK
- One stage at a time; wait for my phone test
- Beginner build steps; without a computer, use GitHub Actions
- Test and commit each stage
- Never modify originals; exports match preview
- Handle crashes, low storage, failed exports
- Ask before uploading anything; store API keys securely; never switch providers silently
- Only properly licensed code and assets; disclose F-Droid anti-features
- Never commit passwords or signing keys
- Save this as SPEC.md; keep PROGRESS.md
- Never claim untested things work
- Say when something isn't realistic
