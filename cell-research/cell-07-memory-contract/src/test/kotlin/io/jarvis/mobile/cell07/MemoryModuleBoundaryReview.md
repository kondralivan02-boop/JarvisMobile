# CELL-07 Boundary Review Checklist

## Required checks

- Module can be disabled without disabling Jarvis.
- Disabled CELL does not provide context.
- User instructions have a separate management path.
- AI cannot self-confirm instructions.
- Memory never grants permissions.
- Memory never executes actions.

## Visual integration note

CELL settings should be represented as Jarvis settings/preferences, not as a standalone application.

The user manages memory through Jarvis UI:

- Memory enabled/disabled.
- Saved instructions.
- Personalization controls.
- Delete memory controls.
