# Э3 Handoff — after Э2.3 port-owned verify

**From:** `experiment/lab-cognitive-e2-3-port-owned-verify-20261019`  
**Parent Э2.2 HEAD:** `2da71ad554d8bfb06501b796640162ad11d113a9`  
**DEVICE VERIFIED:** NO · **BUILT:** NO (owner: no APK this stage)

## What Э2.3 closed

1. **Port-owned verify:** `observe()` alone produces `VerifiedSeen` after re-sampling registered `TaskStateSource` + session/world providers. Public `verifySeen(supplier)` removed. `VerifiedSeen` requires port SEAL (forgery throws `UNTRUSTED_VERIFIED_SEEN_FORGERY`).
2. **No self-declared device trust:** public `installWorldEpochProvider` wraps providers in a diagnostic gate (forced `SYNTHETIC_DIAGNOSTIC`, `isTrustedDeviceFact=false`). Trusted path needs unmintable `DeviceTrustToken` (unused in Э2.3).
3. **Provider identity pin:** currency carries `worldProviderGeneration` / `sessionProviderGeneration`; mid-reasoning replace with same epoch → `PROVIDER_REPLACED`.

## What Э3 must do

1. Owner decision on live execution from `factEligible` VerifiedSeen only (still OwnerGate + AndroidOperationAuthority) — or keep forever read-only.
2. If a trusted device `WorldEpochProvider` is ever added: mint `DeviceTrustToken` via a sealed binder, never via public install.
3. New diagnosticsLab APK only when owner requests device re-verify after Э2.3.
4. Lab versionCode 7 stable; protected components untouched.

## Residual risks

- Lab GoalReasoningCore/VolumeMeaningPort still accept `SYNTHETIC_DIAGNOSTIC` for diagnostic planning; execution consumers must use `factEligible` (always false until trusted token path exists).
- Direct `GoalReasoningCore.propose` residual in lab helpers unchanged.
