# A2 Handoff — Cognitive Shadow diagnostics isolation

**Branch:** `fix/lab-cognitive-shadow-a2-20261020`  
**Parent (A1):** `26ea3a7c7dfae958071132afb4e1c0f4db4d4138`  
**Status:** COMMITTED / TESTED / ANDROID COMPILE · BUILT APK=NO · DEVICE VERIFIED=NO  
**PR:** none (owner: do not open)

## Problem

`LabCognitiveShadowRunner.runAuto()` mutated production globals:
`AgentCommandCancellation.cancel()`, `TaskContext.invalidateAll()`,
production `CognitiveShadowPort.install` / `resetProviders`, and
`LocalBrainShadowObserver.install` (which itself invalidates TaskContext).

## Fix

`runAuto` uses only `CognitiveShadowPort.isolatedForTests()`:
- Diagnostic providers/adapter/task-source on Isolated
- Diagnostic STOP = Isolated `ownerActive` / `stillActive` (no global cancel)
- Production snapshot asserted at end (providers/enabled/taskSourceGen identical)
- External user STOP during diagnostics may advance epoch; diagnostic must not block it
- `prepareExistingVolumeMeaning` kept for JVM harnesses only — unused by `runAuto`

## Requirements 1–8

1–4: live user task / epoch / TaskContext / production providers preserved by runAuto alone  
5: diagnostic STOP ≠ user STOP; user STOP during runAuto still cancels user epoch  
6–7: OBSERVE-ONLY, production OFF unchanged, factEligible=false, dispatch=0  
8: G2/ownership/cancellation/clarification/task-flow/authority/voice/intent/stress/Memory V3 regressions green  
