# Stage 13 — Editable captions, templates, review and content library

Read [RULES.md](../RULES.md). Templates/review/content are allocated here after stage 12; their original text is unchanged. This is a particularly large stage, not a promise of a quick delivery.

## Original stage requirement
13. Editable captions: caption styles, word-by-word highlight, SRT import/export, burn-in

## Storage, backups and templates
- Templates: small, shareable, versioned files with edits, timing and styles, but no personal media or file paths
- Apply a template to another video; if the length differs, offer to trim, stretch timing or keep start/end anchors, then preview
- Leave speech captions out of templates by default
- Include only fonts, stickers and sounds whose licenses allow sharing; report missing ones and offer replacements
- Validate imported templates and treat them as untrusted files
- When a video is longer than a template, offer "Cut to template length", apply it straight away with a preview, and let me move the cut points or undo; never change the original

## Sharing for review (no server; share files with any app)
- Share as a template (edits only) or as a review package (project plus an optional low-res preview video, or full media if chosen)
- Show exactly which files will be shared and ask first; exclude API keys, file paths and usage history
- Reviewers can add timestamped comments and suggest edits
- Returned suggestions never overwrite my project: show the changes, preview them, and let me accept or reject each one
- Handle version mismatches and missing media or fonts
- "I already have the video": open a shared edit, pick my own copy of the original, check duration and file fingerprint (warn if different, but allow), then apply the edits as adjustable layers with preview
- Sharing needs no account, hosting or paid service: export a file and send it with any app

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

## Dependencies and boundaries

- **Approved:** store per-word text/start/end timestamps and timing provenance in project data, preserving them across save/open, undo and backup/restore. Plain SRT supplies caption-level timing only: any derived word timing must be visibly labeled **estimated**, including in highlights/timing UI. Preserve that label until timing is explicitly corrected; do not present interpolation as speech alignment. SRT export cannot preserve all project-only per-word provenance, so explain that limitation. Caption editing/SRT remain usable before stage-14 transcription.
- Unified content management reuses font/LUT/audio import already introduced. Add model/transcription integration when stage 14 exists; a common library is not permission to build the later model engine early. File import comes before optional in-app downloads.
- Shared files must also exclude undo history by default unless explicitly chosen (stage 2) and obey export metadata privacy (stage 10). Check embedded documents/assets, not just package filenames.
- Untrusted archive paths, sizes, nested assets, versions and shader behavior require a security design. No validator can promise all GPU drivers are immune to malicious shaders; the original no-crash requirement is retained and its feasibility risk is recorded in `PROGRESS.md`.

## Planned stage gate

Test caption styles/editing/timing/highlight/SRT round-trips/burn-in; template length choices and adjustable cuts; file manifests, consent, privacy, fingerprint warnings, review accept/reject and version/missing-asset recovery. Test malformed/oversized packs, unsafe paths and shader limits without claiming universal crash immunity. Record results, commit and wait for the phone test.
