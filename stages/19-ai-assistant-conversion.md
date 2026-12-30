# Stage 19 — Optional AI assistant and conversion instructions

Read [RULES.md](../RULES.md). Existing editing features must remain usable without an AI provider.

## Original stage requirement
19. Optional AI assistant: tools generated from actions, editable instructions, user's provider, off by default. Show plan, require approval, one-tap undo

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

## Dependencies and boundaries

Built-in conversion/safety rules apply as earlier format-import/export features appear; they are not deferred to stage 19. Only the optional AI adaptation/assistant is here. Generate tool definitions from the actual typed action registry rather than a separate hand-maintained feature list. Treat AI output as untrusted and do not execute arbitrary downloaded/generated code. Preserve explicit plan/approval boundaries, secure keys, provider identity and a single undoable approved edit batch for the promised one-tap undo.

## Planned stage gate

Test off-by-default/local-only use, minimal module loading and debug disclosure, invalid/ambiguous actions, plan rejection, approved execution/undo, provider failures/charges/consent and key redaction. Validate AI-adapted text formats without bypassing shader/file safety limits. Record results, commit and wait for the phone test.
