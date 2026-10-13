# Documentation Restructure Audit

Date: 2026-10-13

## Purpose

Create a standard documentation layout for AI-agent handoff without changing project code or architecture.

## Current migration status

### KEEP

Technical documents that describe active architecture, components, interfaces and validated design decisions.

Examples:

- Hearing Engine documentation.
- JarvisLab documentation.
- Architecture and integration specifications.

Destination:

- docs/architecture/
- docs/experiments/

### MERGE

Documents containing active operational context that should be consolidated into the agent workflow documents.

Targets:

- HANDOFF.md
- STATUS.md
- CURRENT_TASK.md

Examples:

- old Codex handoff documents;
- build checkpoint documents containing active status.

### ARCHIVE

Historical records that remain valuable but are no longer the primary source of current state.

Examples:

- completed experiment reports;
- old build checkpoints;
- previous handoff snapshots.

Destination:

- docs/archive/

### DELETE

No documents confirmed for deletion at this stage.

Deletion requires confirmation that the file is only a duplicate, empty file, temporary copy, or contains no unique project information.

## Protected rules

- No source code changes.
- No architecture changes.
- No deletion before content audit.
- Historical decisions must remain recoverable.

## Remaining work

- Complete file-by-file inventory.
- Move approved historical documents into archive.
- Merge active state information into standard agent documents.
- Verify final documentation tree.
