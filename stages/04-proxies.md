# Stage 4 — Low-resolution proxies

Read [RULES.md](../RULES.md).

## Original stage requirement
4. Low-res proxies; export from originals

## Dependencies and boundaries

- Reuse shared progress/cancellation, safe bounded caching, source links and stage-3 relinking. Pause proxy work during playback as required by stage-2 performance rules.
- Normal exports must resolve back to originals. If an original is missing, offer relinking rather than silently substituting a proxy. Protected recovery-copy choices follow only in stage 5.
- Preserve the stage-5 requirement that Original is visible and selected by default for proxy and export settings separately. Proxies are an explicit editing choice, not permission to lower output quality. Full quality-slider UI remains stage 5.
- Get working proxies through the phone-test gate before adding recovery copies in stage 5, as approved by the user.

## Planned stage gate

Test proxy generation/cancel/failure/cleanup, playback/source switching, stale caches and missing-original relinking/errors. Verify export uses originals and compare phone performance. No recovery copies yet. Record results, commit and track physical phone checks under the [current continuation instruction](../APPROVED-CHANGES.md).
