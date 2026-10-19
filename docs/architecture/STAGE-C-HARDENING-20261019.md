# Stage C hardening (Lab only)

**Date:** 2026-10-19. **Base:** `experiment/stage-c-owner-integration-20261019` @ `8cc60fed0bcdee98af6667dcfb23e9bbfedd0480`.

## Defects reproduced on the base SHA

1. `restart()` rewound `ownerGeneration`, so a stale `Binding` could match a new live owner.
2. `OwnedProposal` had no re-validation API after cancel/rebind.
3. `proposeIfOwned` took only a frozen `LiveState`, so STOP during reasoning could not invalidate mid-call.

## Fixes

- `TaskOwnershipContract.restart()` clears the live slot only; generations stay monotonic in-process.
- `TaskOwnedReasoningGate.acceptIfOwned` re-checks the live owner against freshly sampled state.
- `proposeIfOwned` accepts `() -> LiveState` and re-samples after `GoalReasoningCore.propose`.

Integration flags remain OFF. No CELL, OwnerGate, ActionEngine or production caller changes.

## Reproduce

```bash
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
```
