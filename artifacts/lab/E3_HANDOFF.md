# Э3 Handoff — after Э2.2 currency recheck

**From:** `experiment/lab-cognitive-e2-2-currency-recheck-20261019`  
**Parent Э2.1 HEAD:** `9ca415d31009772d8e553bdb9a1bdd5bcf5fdb66`  
**DEVICE VERIFIED:** NO (v12 A52 covered Э2.1; Э2.2 JVM-only this pass)

## What Э2.2 fixed

1. **Post-reasoning currency recheck:** `verifySeen(pre, currentCurrency: () -> …)` re-samples session/world/TaskContext after the adapter returns. Session-only or world-only flip mid-reasoning → `STALE_SESSION_GENERATION` / `STALE_WORLD_EPOCH`; provider Unavailable → `UNAVAILABLE_*`.
2. **Synthetic ≠ fact:** `VerifiedSeen.factEligible` / `diagnosticOnly`; provenance from `WorldEpochProvider` only (caller `DEVICE_ADAPTER_CLAIM` cannot elevate). `MockShadowActionConsumer` refuses with `SYNTHETIC_NOT_FACT`.
3. No APK in this pass (owner decision). diagnosticsLab stays at v12 until a later build is requested.

## What Э3 must do

1. Owner decision: keep forever read-only, or approve VerifiedSeen → ActionEngine candidate behind OwnerGate + AndroidOperationAuthority (factEligible only).
2. Optional trusted device `WorldEpochProvider.isTrustedDeviceFact()=true` (AudioManager) — separate from diagnostic synthetic.
3. A52 re-run only if a new diagnosticsLab APK is built after Э2.2.
4. No auto-merge; Lab versionCode 7 stable; protected components untouched.

## Residual risks

- Lab volume planning still accepts `SYNTHETIC_DIAGNOSTIC` observations inside GoalReasoningCore/VolumeMeaningPort for diagnostic planning; they never become `factEligible` VerifiedSeen facts for execution consumers.
- Direct `GoalReasoningCore.propose` residual in lab helpers unchanged.
