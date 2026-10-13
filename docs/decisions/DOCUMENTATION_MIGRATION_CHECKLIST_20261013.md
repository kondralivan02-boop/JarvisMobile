# Documentation Migration Execution Checklist

Date: 2026-10-13

## Scope

Documentation only. No source code, architecture, or production behavior changes.

## Current migration rules

- KEEP: active technical references and architecture decisions.
- MERGE: current operational state into HANDOFF.md, STATUS.md, CURRENT_TASK.md.
- ARCHIVE: completed experiments, old handoffs, and historical checkpoints after verification.
- DELETE: only confirmed duplicates, empty files, and temporary copies.

## Completed

- [x] Agent entry documents exist.
- [x] Current task state is tracked.
- [x] Documentation folders exist.
- [x] Migration work is tracked separately from code changes.

## Remaining

- [ ] Finish file-by-file classification.
- [ ] Archive confirmed historical documents.
- [ ] Update references after archive moves.
- [ ] Perform final documentation tree verification.
