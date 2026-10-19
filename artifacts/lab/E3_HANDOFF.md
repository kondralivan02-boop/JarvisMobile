# Э3 Handoff — after Э3.1-FIX (trusted path CLOSED / HOLD)

**From:** `experiment/lab-cognitive-e3-1-trusted-device-state-20261019`  
**Parent (FAIL tip):** `47342c47714ea264f82e38e0a90e004a1dc16793`  
**Status:** **Э3.1 HOLD** — trusted Android device path closed until a real read-only Android sampler is privately owned.  
**DEVICE VERIFIED:** NO · **BUILT:** NO · **Э3.2+:** HOLD · **PR:** none

## Owner FAIL (47342c47) — closed in FIX

| ID | Defect | Fix |
|----|--------|-----|
| F1 | Public `RuntimeTrustedDeviceAccess.enable/set/bump` made arbitrary numbers factEligible | All methods return `TRUSTED_DEVICE_PATH_CLOSED`; Isolated cannot activate trust |
| F2 | Hardcoded trusted defaults 6/15 and worldEpoch=1L | Removed; no trusted defaults |
| F3 | Epoch only changed via public `bumpWorldEpoch` | Bump closed |
| F4 | Non-atomic activate/disable vs observe | Trusted activation removed; provider install + currency sample share `providerGate` |

## Current contract

1. `factEligible` is **always false** (trusted Android path CLOSED / HOLD).
2. Caller `volumeIndex`/`volumeMax` → `callerSuppliedVolumeHint=true` → always `SYNTHETIC_DIAGNOSTIC`.
3. Public `installTrustedDeviceWorldEpochProvider` → `TRUSTED_DEVICE_INSTALL_FORBIDDEN`.
4. Public `installWorldEpochProvider` → `DiagnosticWorldEpochGate` only.
5. Currency sample / provider mutate under one lock; mid-reasoning install → `PROVIDER_REPLACED` / `SESSION_PROVIDER_REPLACED`.
6. No live ActionEngine; `androidDispatchCount=0`.

## What next (do not start here)

1. Privately own a real Android read-only sampler (e.g. AudioManager) without new permissions — only then reopen trusted path.
2. Owner decision on live execution from factEligible VerifiedSeen.
3. diagnosticsLab APK / DEVICE VERIFIED only on owner request.

## Residual risks

- `RuntimeTrustedDeviceAccess` stubs remain public as explicit denials (cannot elevate trust).
- Isolated still exists for task-source race tests; cannot open trusted path.
- JVM PASS ≠ Android/device verification.
