# Э3 Handoff — after Э3.1 trusted device state

**From:** `experiment/lab-cognitive-e3-1-trusted-device-state-20261019`  
**Parent Э2.5 HEAD:** `71b01edfb70123493c5d73f8c6c6bc8d1371192c`  
**DEVICE VERIFIED:** NO · **BUILT:** NO · **Э3.2+:** HOLD · **PR:** none

## What Э3.1 closed

1. **Private runtime-owned trusted world/volume** inside `CognitiveShadowPort.Engine` — identity `runtimeOwnedTrustedWorld` / `runtimeOwnedTrustedVolume`. OFF by default.
2. **Public trusted install forbidden:** `installTrustedDeviceWorldEpochProvider` → `TRUSTED_DEVICE_INSTALL_FORBIDDEN` (no mutation). `DeviceTrustToken` remains unmintable.
3. **Public `installWorldEpochProvider` always diagnostic** (`DiagnosticWorldEpochGate`) and **demotes** any prior trusted activation.
4. **`RuntimeTrustedDeviceAccess.enable/disable`** activates only the private provider (no caller-supplied provider). Experimental; OFF by default.
5. **`factEligible=true`** only when `isTrustedDeviceFactSource()` (private identity + `DEVICE_ADAPTER_CLAIM`). Synthetic self-declaration stays `factEligible=false` / `SYNTHETIC_NOT_FACT`.
6. Currency recheck retained: cancel, stale world, `PROVIDER_REPLACED`, parallel `shouldContinue`.
7. **No live ActionEngine** — even factEligible VerifiedSeen → consumer `SHADOW_NOT_EXECUTABLE`; `androidDispatchCount=0`.

## JVM evidence

- shadow **pass=44 fail=0 inconclusive=0**
- New: trusted install forbidden, self-declared synthetic, factEligible path, demote, STALE_WORLD / PROVIDER_REPLACED / cancel / parallel under trusted mode

## Visibility (not a trust boundary)

| Member | Visibility | Behavior |
|--------|------------|----------|
| `RuntimeTrustedDeviceAccess.enable/disable/isActive/bumpWorldEpoch/setVolumeFacts` | public | enables **private** sampler only; OFF by default |
| `installTrustedDeviceWorldEpochProvider` | public | always FORBIDDEN |
| `installWorldEpochProvider` | public | diagnostic gate; demotes trust |
| `DeviceTrustToken` | public class, private ctor | unmintable |
| `isTrustedDeviceFactSource` | public | identity check |
| `runtimeOwnedTrustedWorld` / Engine | private | not callable |
| `internal` | — | **not** used as security |

Residual: anyone can call `RuntimeTrustedDeviceAccess.enable()` (elevates factEligible using private sampler values, not inject a foreign provider). Reflection can reach privates — not a security mechanism.

## What next (HOLD — do not start in this stage)

1. Wire private sampler to real Android read-only APIs (AudioManager etc.) without new permissions — only when owner requests.
2. Owner decision on live execution from factEligible VerifiedSeen (OwnerGate + AndroidOperationAuthority).
3. diagnosticsLab APK / DEVICE VERIFIED only on owner request.
4. Protected components untouched.

## Residual risks

- `RuntimeTrustedDeviceAccess.enable` is public experimental (documented).
- Isolated harness still public for JVM races.
- Direct `GoalReasoningCore.propose` residual; live ActionEngine not connected.
- JVM epoch/volume values are private store defaults until real Android probe is owned-wired.
