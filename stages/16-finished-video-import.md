# Stage 16 — Work with finished videos

Read [RULES.md](../RULES.md).

## Original stage requirement
16. Import finished videos: extract audio and subtitles, detect cuts, save frames

## Dependencies and boundaries

Reuse media import, captions, audio, project links and shared tasks. Embedded subtitle extraction is distinct from the experimental OCR of burned-in text in stage 17. Cut detection is a suggestion requiring preview, not recovery of an unavailable original project. Saved frames/audio/subtitles inherit applicable export privacy checks.

## Planned stage gate

Test supported embedded tracks, missing/unsupported subtitles, cut-detection accuracy/preview, frame timestamps/orientation/color, extraction cancellation and low-storage handling. Record results, commit and wait for the phone test.
