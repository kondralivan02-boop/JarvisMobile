# Э3 Handoff — G2-FIX2 (trusted path still HOLD)

**From:** `experiment/lab-cognitive-e3-1b-android-sampler-20261019`  
**Parent (Э3.1b PARTIAL):** `4d8ada8fff1f5c6c32ee46aa813ed3c01deba61b`  
**G2-FIX2 base (rechecked):** `1a5cdeab123a302722cd1a78eb4601126823b7c4`
**Status:** **Э3.1 HOLD** — private Android sampler + FIX for review G1–G5; **factEligible=false**.  
**DEVICE VERIFIED:** NO · **BUILT APK:** NO · **Э3.2+:** HOLD · **PR:** none

## Review defects closed

| ID | Defect | Fix |
|----|--------|-----|
| G1 | `callerSuppliedVolumeHint` skipped STALE_VOLUME / VOLUME_SOURCE_REPLACED | Removed `ignoreVolume`; volume checks always apply; flag only tightens (`CALLER_HINT_FORBIDS_DEVICE_CLAIM`) |
| G2 | Both public attach and runtime-owned lambda registration allowed spoofing | Attach stays forbidden; lambda registration removed. Context-only bind constructs a private final reader inside the port; no callback can enter the platform source. |
| G3 | No volume source provenance; platform silently overrode diagnostic | `VolumeSourceKind` in currency (`ANDROID_PLATFORM` / `DIAGNOSTIC` / `UNAVAILABLE`); kind change → `STALE_VOLUME_SOURCE_KIND` |
| G4 | Test hooks released `providerGate` mid-sample | Hooks removed from src/main; atomicity probe uses blocking provider + concurrent install → null (no mix) |
| G5 | AudioManager read under `providerGate` | Volume read outside gate; generation/identity re-checked after read |

## Contract (unchanged HOLD)

1. `factEligible` always false; JVM → `SYNTHETIC_DIAGNOSTIC`.
2. OFF by default; `androidDispatchCount=0`.
3. Cancel / stale / provider-replacement checks preserved.
4. Public foreign volume-reader attach closed; diagnostic `installVolumeFactsProvider` still labels `DIAGNOSTIC`.

## G2-FIX2 boundary

The previous G2 closure claim was incomplete: `registerRuntimeOwnedAndroidVolumeRead(lambda)` was publicly callable and could label synthetic values `ANDROID_PLATFORM`.

That method no longer exists. `CognitiveShadowPort.bindAndroidVolume(Context)` creates a private final `AndroidVolumeRead` containing the fixed AudioManager reads. `AndroidVolumeSampler` only delegates the bind. Kotlin `internal` is not used as a trust boundary. Invalid/missing platform reads are `UNAVAILABLE`; diagnostic providers remain `DIAGNOSTIC`. This boundary prevents callback injection through supported APIs; it does not claim protection against hostile reflection, modified bytecode, or a compromised Android framework.

The host suite compiles both files with test-only Android fixtures. Negative compiler probes (with friend access) reject old lambda registration, lambda bind, and private reader construction. Runtime probes cover invalid reads, generation preservation on failed bind, and detach during an out-of-gate platform read. Host results do not establish Android/device behavior.

## G2-FIX2 verification — 2026-10-19

- Regression on baseline: shadow suite 51 PASS / 1 FAIL; failure identifies the public `registerRuntimeOwnedAndroidVolumeRead(Function0)` method.
- Fixed shadow suite: 55 PASS / 0 FAIL / 0 inconclusive; 3 negative compiler probes PASS; dispatch=0. Platform provenance still produces synthetic observations with factEligible=false.
- 11 host scripts PASS: cognitive shadow runtime, agent runtime cancellation, runtime task flow, clarification meaning, voice clarification shadow, Android volume observation, Android torch observation, ownership bypass, isolated cycle, core runtime contract, task continuity.
- All 15 static validators listed in `scripts/build_lab.sh` PASS (Windows Python UTF-8 mode and Git/Bash PATH configured).
- `:app:compileLabKotlin` attempted through the repository Gradle wrapper with JDK 17.0.20.1. BLOCKED before source compilation: `com.android.application` 9.4.1 could not be resolved from Google, Maven Central or Gradle Plugin Portal. An initial wrapper launch used PATH Java 8; explicit JDK 17 removed that launcher blocker.
- Android SDK/platform tools were not found in the checked locations. No APK/AAB produced; no device test. GitHub Actions not invoked. Android compilation remains required in a prepared environment with the configured AGP and SDK.

## What next (do not start)

1. Owner decision to reopen trusted path.
2. Э3.2 / live execution — only on owner request.
3. DEVICE VERIFIED / APK — only on owner request.
