# CELL-07 Contract Boundary Specification

Status: Architecture foundation

## Purpose

Define the boundary between JarvisMobile and CELL before implementation.

CELL provides controlled memory context. CELL does not provide authority.

## Core rule

Memory != Permission
Context != Command
History != Current State
Intelligence != Authority

## Read boundary

Jarvis may request context through a read-only memory contract.

The result contains:

- applicable confirmed records;
- source metadata;
- validity information;
- scope information.

The result never contains:

- permission to act;
- action requests;
- owner approval;
- policy overrides.

## Management boundary

Memory management is separate from memory reading.

Management operations:

- create candidate;
- confirm candidate;
- update record;
- delete record;
- wipe CELL state.

These operations require a trusted user interaction path.

## First implementation scope

CELL-07 starts with:

- User Instructions;
- Preferences;
- Behavioral Corrections;
- Project Context.

Temporary Context remains session scoped.

## Forbidden dependencies

CELL must not depend on:

- Action Dispatcher;
- Android capability APIs;
- Permission APIs;
- OwnerGate bypass paths.

## Lifecycle requirements

OFF, DELETE and WIPE invalidate previous results.

A result created before state change cannot be published afterwards.

## Implementation order

1. Contract types.
2. Test implementation.
3. Lifecycle validation.
4. Integration bridge.
5. Production decision.
