# Stage 3 — Autosave, project management, storage, backup and relinking

Read [RULES.md](../RULES.md). Earlier persistent history must remain intact.

## Original stage requirement
3. Autosave, projects, thumbnail cache, safe cache clearing

## Storage, backups and templates
- Projects save edit instructions and links to originals, never altering the originals
- Let the user choose per project: link to originals (saves space) or keep a copy inside the project (safer, uses more space)
- "Free up space" removes only files that can be rebuilt (proxies, thumbnails, pre-renders), showing the size first
- Project backup and restore, with relinking of moved or missing media; do not expect zipping to shrink videos much

## Dependencies and boundaries

- Extend approved stage-2 basic saving into autosave/full project management and safe cache UI. Thumbnail caching begins with the stage-2 shared performance work. Protect project data, persistent history and later word timestamps/provenance through migrations/cleanup.
- **Approved timing:** no recovery-copy feature here. All recovery-copy choices/protections move intact to stage 5, after stage-4 proxies have passed their gate. Relinking and ordinary per-project media copies remain here.
- Future templates and file-based review are after stage 12 and allocated to stage 13. The tutorial is due before the early release and retained in stage 10.
- Leave protected recovery-copy behavior to stage 5; ordinary per-project copies are not recovery backups.

## Planned stage gate

Test autosave/reopen/crash handling, link-versus-copy choices, moved/missing originals, relinking, low-space failures and backup/restore. Show cleanup sizes first; prove cleanup preserves originals, project copies and history. No recovery-copy generation yet. Record results, commit and track phone checks separately under the [current continuation instruction](../APPROVED-CHANGES.md).
