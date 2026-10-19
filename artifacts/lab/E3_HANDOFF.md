# Э3 Handoff — after Э3.1b-FIX (G1–G5 closed; trusted path still HOLD)

**From:** `experiment/lab-cognitive-e3-1b-android-sampler-20261019`  
**Parent (Э3.1b PARTIAL):** `4d8ada8fff1f5c6c32ee46aa813ed3c01deba61b`  
**Status:** **Э3.1 HOLD** — private Android sampler + FIX for review G1–G5; **factEligible=false**.  
**DEVICE VERIFIED:** NO · **BUILT APK:** NO · **Э3.2+:** HOLD · **PR:** none

## Review defects closed

| ID | Defect | Fix |
|----|--------|-----|
| G1 | `callerSuppliedVolumeHint` skipped STALE_VOLUME / VOLUME_SOURCE_REPLACED | Removed `ignoreVolume`; volume checks always apply; flag only tightens (`CALLER_HINT_FORBIDS_DEVICE_CLAIM`) |
| G2 | Public `RuntimePlatformVolumeBind.attach(reader)` accepted any reader | `attach(Any?)` → `PLATFORM_VOLUME_ATTACH_FORBIDDEN`; Context-only `AndroidVolumeSampler.bind` |
| G3 | No volume source provenance; platform silently overrode diagnostic | `VolumeSourceKind` in currency (`ANDROID_PLATFORM` / `DIAGNOSTIC` / `UNAVAILABLE`); kind change → `STALE_VOLUME_SOURCE_KIND` |
| G4 | Test hooks released `providerGate` mid-sample | Hooks removed from src/main; atomicity probe uses blocking provider + concurrent install → null (no mix) |
| G5 | AudioManager read under `providerGate` | Volume read outside gate; generation/identity re-checked after read |

## Contract (unchanged HOLD)

1. `factEligible` always false; JVM → `SYNTHETIC_DIAGNOSTIC`.
2. OFF by default; `androidDispatchCount=0`.
3. Cancel / stale / provider-replacement checks preserved.
4. Public foreign volume-reader attach closed; diagnostic `installVolumeFactsProvider` still labels `DIAGNOSTIC`.

## JVM limitation (G2)

Same-module `registerRuntimeOwnedAndroidVolumeRead(lambda)` remains callable from JVM tests (no Android `Context` type in `src/main`). Public attach surface refuses. Exclusive Context-only construction lives in `AndroidVolumeSampler` (lab; not on JVM classpath for shadow suite).

## What next (do not start)

1. Owner decision to reopen trusted path.
2. Э3.2 / live execution — only on owner request.
3. DEVICE VERIFIED / APK — only on owner request.
