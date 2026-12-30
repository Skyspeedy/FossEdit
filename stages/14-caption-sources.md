# Stage 14 — Caption sources and transcription choices

Read [RULES.md](../RULES.md). No computer is available in the user's present setup; the own-computer option remains a requirement for users who have one, not a prerequisite for this user.

## Original stage requirement
14. Caption sources:
    - On-device (default): Tiny/Base/Small, download, delete, speed test, recommendation
    - My computer: whisper.cpp server
    - APIs: separate adapters, starting with Groq, OpenAI, ElevenLabs; require timestamps; no hard-coded model names; show charges
    - Chatbot copy-paste: export M4A (WAV backup) in parts under 10 minutes; Copy button for the prompt below; import replies, add offsets, check errors, preview, offer on-device timing correction
      > Transcribe this audio in its original language. Reply only with valid SRT, using HH:MM:SS,mmm timestamps from the file's start. Short captions. Don't invent words.
    - "Help me choose": suggest on-device Base, Gemini, Groq or own computer, with privacy, cost, limits, setup links and last-checked date

## Dependencies and boundaries

- Integrate whisper.cpp only here; verify source/model licenses, Android/native build compatibility, RAM/storage limits and real speed on this phone. Tiny/Base/Small stay available as specified, but recommendations must reflect measurements rather than promise real-time Small transcription.
- Downloads are user-initiated, visible, cancelable and deletable. Use the shared library/progress/search and pause caption work during playback.
- Discover or configure provider-supported models/capabilities without fixed model-name assumptions. Verify timestamps, word-timing capability and current charges/limits; never silently switch providers. Gemini in Help me choose needs a clear supported route and honest timestamp limitations, not an invented initial API adapter.
- Ask before any media upload, including manual chatbot upload; clearly explain that copying a prompt is not permission to send files. Keep keys secure and out of shared projects, logs and CI.
- **Approved narrow audio-export scope:** build only caption preparation's M4A export, WAV backup and sub-10-minute chunks here. General audio-export/conversion UI and unrelated formats stay last/optional. Other caption-source requirements above are unchanged; this is not an instruction to build only audio export and omit transcription.
- Store returned/corrected per-word timestamps and provenance in project data. For plain SRT-derived word timing, retain the visible **estimated** label rather than claiming exact word alignment; allow the required review/correction.
- Validate returned SRT, offsets and chunk boundaries. Chatbots can hallucinate or produce inaccurate timing despite the prompt; offer the specified on-device correction, and do not claim subtitle timestamps are word timestamps.

## Planned stage gate

Benchmark all specified model choices; test download/cancel/delete and offline transcription. Test own-server configuration when an authorized server is available; otherwise mark untested. Test each API adapter only with approval, credentials and charge disclosure. Check sub-10-minute chunking, M4A/WAV, exact prompt copying, malformed replies, offsets, timing correction and review before adding captions. Record results, commit and wait for the phone test.
