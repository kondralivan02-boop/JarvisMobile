# Cell documentation audit

Date: 2026-10-13

## Scope

Audit target: `cell-research/`

Code changes are excluded. This audit covers documentation organization only.

## Current classification

### KEEP

- `README.md`
  - Keeps experiment purpose, limitations, test results, and separation from production.
- `AGENT_START_HERE.md`
  - AI agent entry point.
- `CURRENT_TASK.md`
  - Current task tracking.
- `PROJECT_RULES.md`
  - Project operating rules.
- `STATUS.md`
  - Current project snapshot.
- `HANDOFF.md`
  - Agent handoff information.

### MERGE

No confirmed merges performed.

Reason:
Existing experiment reports contain historical results and should not be merged into operational documents without losing traceability.

### ARCHIVE

Candidate archive material identified:

- `EXPERIMENT_*.md`
- `CELL04_*.json`
- completed experiment reports
- benchmark scripts and historical experiment records

Archive move is deferred until all files are reviewed individually.

### DELETE

No files marked for deletion.

Reason:
No confirmed duplicates, empty files, or useless temporary documents identified.

## Remaining work

- Complete file-by-file audit of remaining research artifacts.
- Create archive structure after confirming archive candidates.
- Review README links after archive decisions.

## Safety rule

Historical research artifacts must not be removed only because they are old. They are part of the experiment record.
