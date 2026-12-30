# Stage 6 — Transforms, time edits and transitions

Read [RULES.md](../RULES.md).

## Original stage requirement
6. Crop, rotate, speed, reverse, freeze frame, aspect ratio, backgrounds, transitions

## Timeline handles and effect scope
- Handle transitions that no longer fit after a cut moves

## Dependencies and boundaries

- Activate the stage-2 junction's transition add/edit behavior here, preserving the separate rolling-cut and clip-reorder gestures, source bounds, snapping and undo.
- Basic speed is here; advanced draggable speed curves are after stage 10 and allocated to stage 11.
- Reverse, time edits and transitions need measured memory/temporary-storage limits and preview/export agreement; do not assume every operation is provided directly by Media3.
- Optional heavy-section pre-renders must be invalidated after relevant edits and follow the existing performance/cache/progress rules.

## Planned stage gate

Test every transform, time mapping and A/V sync, aspect/background combinations, transition duration changes after rolling cuts, undo/redo and preview/export agreement. Measure long/reversed clips on the phone. Record results, commit and track phone checks separately under the [standing continuation instruction](../APPROVED-CHANGES.md).
