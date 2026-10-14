# CELL-07 Foundation Review Checklist

Status: architecture consolidation

## Scope

This document tracks the final foundation checks before implementation handoff.

## Required boundaries

- Memory != Permission
- Context != Command
- History != Current State
- Intelligence != Authority

## Module boundaries

Jarvis -> CELL Bridge -> Controlled Context

CELL must not:

- execute actions;
- provide permissions;
- bypass Policy or OwnerGate;
- confirm actions on behalf of the user.

## Required implementation order

1. Contract
2. Lifecycle
3. Confirmation flow
4. Bridge policy
5. Adapter
6. Tests
7. Integration

## Lifecycle checks

- OFF blocks memory context.
- DELETE invalidates affected context.
- WIPE removes managed CELL state.
- Stale responses cannot be published after state changes.

## Handoff requirement

Before production integration:

- JVM tests required.
- Android runtime checks required.
- Device validation required.
