# CELL-07 Implementation Package

## Purpose

Implementation handoff for Codex. This document defines the first complete implementation boundary.

## Module responsibility

CELL provides controlled context only.

CELL does not:

- execute actions;
- grant permissions;
- bypass OwnerGate;
- decide on behalf of Jarvis.

## Required layers

```
Memory Contract
        |
        v
Lifecycle Controller
        |
        v
Confirmation Management
        |
        v
Bridge to Jarvis
        |
        v
Lab Tests
```

## Contract requirements

Read path:

- query confirmed records;
- return scope and validity metadata;
- return no authority information.

Management path:

- create candidate;
- confirm exact candidate version;
- revoke record;
- delete record;
- wipe CELL state.

## Lifecycle rules

OFF:

- no new memory usage;
- no publishing of old results;
- pending results become invalid.

DELETE/WIPE:

- invalidate active context;
- clear managed state;
- do not affect other Jarvis modules.

## First implementation scope

Memory types:

- User Instructions;
- Preferences;
- Behavioral Corrections;
- Project Context.

## Test gates

Required before JarvisLab integration:

- unconfirmed memory cannot be returned;
- OFF blocks context;
- stale result after OFF is rejected;
- memory cannot create permission;
- memory cannot trigger action.

## Integration rule

Jarvis communicates only through the bridge contract.

CELL remains replaceable, disableable and isolated.
