# Documentation Inventory

Date: 2026-10-13

## Purpose

Track documentation migration decisions before moving or archiving files.

## Current known groups

| Group | Action | Destination |
|---|---|---|
| Agent entry documents | KEEP | Repository root |
| Architecture documents | KEEP | docs/architecture/ |
| Experiment reports | KEEP / ARCHIVE depending on completion | docs/experiments/ or docs/archive/ |
| Old handoff snapshots | MERGE or ARCHIVE after review | HANDOFF.md / docs/archive/ |
| Old build checkpoints | MERGE active facts, ARCHIVE historical records | STATUS.md / docs/archive/ |

## Confirmed deletions

None.

## Audit status

- [x] Migration rules created
- [x] Documentation categories defined
- [ ] File-by-file inventory complete
- [ ] Historical documents moved
- [ ] Duplicate removal reviewed
- [ ] Final documentation tree verified

## Safety rule

No source code, build files, or project architecture are changed during documentation migration.
