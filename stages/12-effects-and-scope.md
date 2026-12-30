# Stage 12 — Effects, color and explicit scope

Read [RULES.md](../RULES.md).

## Original stage requirement
12. Color adjustments, filters, LUT import, masks, blend modes; zoom, shake, glitch, VHS; presets

## Timeline handles and effect scope
- (Stage 12) Every effect, filter and adjustment has a scope: selected segment, custom time range or entire video
- Show the scope clearly and let it be changed later; global effects include new clips; define and show the order when segment and global effects stack

## Dependencies and boundaries

Keep effects searchable and use shared keyframes, undo, caches and rendering definitions where relevant. Validate LUTs and preserve input files. Recheck HDR/SDR behavior and low-end GPU limits. Stage-13 content-library work must not delay the LUT import explicitly required here.

## Planned stage gate

Test each effect/LUT/mask/blend, scope changes and visibility, stacking order, new-clip inheritance of global effects, time-range boundaries, presets and stale pre-render invalidation. Compare preview/export and measure GPU/thermal behavior. Record results, commit and wait for the phone test.
