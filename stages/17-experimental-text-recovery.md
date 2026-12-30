# Stage 17 — Experimental burned-in text recovery

Read [RULES.md](../RULES.md). Keep this explicitly experimental.

## Original stage requirement
17. Experimental: burned-in text to editable layers (OCR, background fill, preview)

## Dependencies and boundaries

Reuse editable layers, OCR/model licensing checks, local processing safeguards, progress and undo. OCR can misread text; background fill estimates hidden pixels and cannot recover information that is no longer in the file. Do not promise original fonts, exact text timing, perfect fill or reconstruction of the source project. Preview before applying, leaving originals untouched.

## Planned stage gate

Test static/moving text, mixed languages/RTL, difficult backgrounds, OCR correction, fill artifacts, timing/layer editing, resource use and preview/export agreement. Record known failures honestly, commit and wait for the phone test.
