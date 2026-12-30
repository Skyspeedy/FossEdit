# Stage 8 — Timed overlays

Read [RULES.md](../RULES.md).

## Original stage requirement
8. Draggable, timed text, image, video overlays

## Dependencies and boundaries

Reuse named actions, timeline timing, persistent undo/redo, shared search/progress and project storage. Do not bring in the stage-9 full text-style system or stage-11 keyframes early. Keep overlay preview and export composition consistent and measure multi-video decoding limits on the phone.

## Planned stage gate

Test dragging, touch accessibility, layer timing, trim/split interactions, rotated/aspect-changed video, undo/project reopening and overlay export. Verify memory/decoder failures are handled cleanly. Record results, commit and wait for the phone test.
