# Stage 18 — Thumbnail maker

Read [RULES.md](../RULES.md).

## Original stage requirement
18. Thumbnail maker: frames/photos, size presets, crop, color, filters, layers, text styles, stickers, drawing, background removal, PNG/JPEG

## Dependencies and boundaries

Reuse existing text/style/font/layer/effect/removal/content systems and shared action/search/undo interfaces instead of unrelated duplicate tools. Treat imported photos/assets as untrusted files. PNG/JPEG output must inherit default-on metadata removal, view/keep choices and verification while preserving needed orientation/color information.

## Planned stage gate

Test frame/photo import, preset sizes, all edit tools, layer/undo/project behavior, transparency where supported and PNG/JPEG output. Check RTL/emoji, asset licenses, memory use and identifying metadata removal. Record results, commit and wait for the phone test.
