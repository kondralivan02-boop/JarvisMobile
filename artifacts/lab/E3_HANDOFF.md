# Э3 Handoff — after Э3.1b (private Android sampler; trusted path still CLOSED)

**From:** `experiment/lab-cognitive-e3-1b-android-sampler-20261019`  
**Parent (Э3.1-FIX):** `9b0a2196489cd907d4149a277bcb7173a89134f5`  
**Status:** **Э3.1 HOLD** — private read-only Android volume sampler exists; **factEligible stays false**.  
**DEVICE VERIFIED:** NO · **BUILT:** NO · **Э3.2+:** HOLD · **PR:** none (owner: do not open)

## Owner decisions carried forward

| Item | State |
|------|-------|
| Э3.1-FIX (F1–F4) | Accepted — public trust elevation closed |
| Э3.1 | HOLD |
| Э3.2 | Do **not** start |
| Trusted path open | Only by separate owner decision |

## Э3.1b contract

1. `AndroidVolumeSampler` (lab) reads STREAM_MUSIC via `AudioManager` + `Context`; no new permissions.
2. Bind only through `CognitiveShadowPort.RuntimePlatformVolumeBind` → `PLATFORM_VOLUME_BOUND_TRUST_CLOSED`. No public volume setters; caller data never becomes trusted facts.
3. `TrustedCurrency` includes `volumeIndex` / `volumeMax` / `volumeSourceGeneration`. `installVolumeFactsProvider` and platform attach/detach bump generation.
4. Post-verify rejects `STALE_VOLUME` / `VOLUME_SOURCE_REPLACED` unless `callerSuppliedVolumeHint=true` (flag is non-tautological).
5. `ownerActive` comes from the same `CurrencySample` as post-currency (one `providerGate` sample).
6. Without a real Android observation (JVM), provenance is always `SYNTHETIC_DIAGNOSTIC`, `factEligible=false`. JVM provider stubs are not Android reads.
7. Cancel / stale / provider-replacement checks preserved; OFF by default; `androidDispatchCount=0`.

## What next (do not start here)

1. Owner decision to reopen trusted path (`factEligible`) after reviewing sampler ownership.
2. Owner decision on live execution from factEligible VerifiedSeen (Э3.2).
3. diagnosticsLab APK / DEVICE VERIFIED only on owner request.

## Residual risks

- Binding a fake `PlatformVolumeReader` on JVM can supply numbers into currency but **cannot** set `factEligible=true`.
- Mid-sample race hooks exist only on `Isolated` (production sample stays one locked critical section).
- JVM PASS ≠ Android/device verification.
