# Э3 Handoff — after Э2.4 task-source pin

**From:** `experiment/lab-cognitive-e2-4-task-source-pin-20261019`  
**Parent Э2.3 HEAD:** `9469bb205e6eda8ca8565b3e2c0354c746dfb7ff`  
**DEVICE VERIFIED:** NO · **BUILT:** NO (owner: no APK) · **Э3:** HOLD · **PR:** none

## What Э2.4 closed (C1/C2/C3)

1. **C1 sealed TaskStateSource:** public `installTaskStateSource` always returns false / never binds. Runtime binds once via `issueTaskStateBindTokenOnce` + `bindTaskStateSource` (token sealed with `TASK_BIND_SEAL`). `taskSourceGeneration` pinned in pre-currency; mid-flight replace → `TASK_SOURCE_REPLACED`.
2. **C2 no per-call reinstall / no shouldContinue capture:** `AgentRuntime` binds a single `RuntimeBoundTaskStateSource` that reads only `TaskContext` + `AgentCommandCancellation`. Per-observe cancel stays on the call’s `stillActive` / `shouldContinue`.
3. **C3 race miss = INCONCLUSIVE:** JVM + Lab runners report `pass` / `fail` / `inconclusive` separately; missed latch ≠ FAIL and ≠ PASS.

## JVM evidence (this stage)

- `test_cognitive_shadow_runtime_jvm.sh` → **pass=33 fail=0 inconclusive=0** (incl. foreign install reject, TASK_SOURCE_REPLACED, parallel shouldContinue isolation)
- Prior 30 probes retained; +3 E2.4 probes

## What Э3 must do (still HOLD)

1. Owner decision on live execution from `factEligible` VerifiedSeen only — or keep read-only.
2. Trusted device `WorldEpochProvider` only via unmintable `DeviceTrustToken` binder.
3. diagnosticsLab APK only when owner requests device re-verify.
4. Lab versionCode 7 stable; protected components untouched.

## Residual risks

- `replaceTaskStateSourceForTests` / `resetProvidersForTests` remain test hooks (generation-bumping).
- Reflection can still forge seals/tokens at JVM level.
- Direct `GoalReasoningCore.propose` residual unchanged; planning may still see `SYNTHETIC_DIAGNOSTIC`.
- Live ActionEngine not connected (by owner decision).
