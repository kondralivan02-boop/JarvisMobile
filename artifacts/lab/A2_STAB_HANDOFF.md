# A2 Stabilization Handoff — Lab APK readiness

**Branch:** `fix/lab-a2-stabilization-apk-20261020`  
**Tip at docs close:** see latest commit on branch (do not self-refer in this file).  
**SHA-record commit:** `ba137092e17c3c436b0e6556cc1961906b3e1c09`  
**Docs+logs commit:** `e289c77e941caaa990d0bddad715dc4728ad3358`  
**Fix commit:** `a2af4c68925208392f21fd963a446455d5da0d50`  
**Base (A2.2 tip / parent of fix):** `459f5c9f3ecdb82399569c9fc558503f1e465963`  
**PR:** none (owner: do not open)

## STATUS

| Gate | Result |
|------|--------|
| COMMITTED | YES (this branch only) |
| TESTED | YES |
| ANDROID COMPILE | YES (`compileLabKotlin`, `compileDiagnosticsLabKotlin`) |
| BUILD SANITY (`:app:assembleLab`) | YES (VM debug signer — not owner APK) |
| OWNER APK | НЕ ПРОВЕРЕНО — owner PC `D:\JarvisBuild` |
| DEVICE VERIFIED | НЕТ |

## Dependency contour (enumerated before edit)

| Component | Role | Call sites touched |
|-----------|------|--------------------|
| `TaskOwnershipContract.Store` | Per-realm live owner + generation | production + IsolatedDiag private Store |
| `TaskOwnedReasoningGate.bindOwnership(..., ownership: Store)` | Explicit store required | Core contract, Stress, Memory V3, Stage C / gate tests |
| `CognitiveCoreRuntimeContract.runOwnedVolumeDemo(..., ownership)` | Forwards Store into gate | DiagAdapter only |
| `CognitiveShadowDiagAdapter(ownershipStore)` | No default store; constructor required | IsolatedDiag, LabAdapter.shared=production, tests |
| `CognitiveShadowLabAdapter` | Production singleton → `TaskOwnershipContract.production` | User / JVM production path |
| `LabCognitiveShadowRunner.gateProductionUnchanged` | Strict production isolation + attribution | `runAuto(attributedProductionObserves?)` |
| `InstrumentedOwnershipStore` | **Test fixture only** (issue latches) | `tests/fixtures/...` — never Lab runtime |
| Production path | Unchanged AgentRuntime / ActionEngine / OwnerGate / Hearing / MainActivity | `app/src/main` **diff empty vs base** |

**Not weakened:** CELL OFF, Shadow observe-only, `androidDispatchCount=0`, `factEligible=false`, `SYNTHETIC_DIAGNOSTIC`, Memory ≠ Permission.

## Fix (one consistent set)

1. **Ownership:** removed ThreadLocal `withStore` and silent production fallback. Store is an explicit parameter end-to-end. Missing/ambiguous realm cannot default to production.
2. **Production gate:** stats/lastObservation drift without matching `attributedProductionObserves` → **FAIL**. Matching independent attribution → **StatsDrift / INCONCLUSIVE**. Provider/enabled/taskSource/ownership identity regressions → **FAIL**.
3. **Test hooks:** removed `armNextRunAutoOwnershipIssueHooks` / production Store latches from Lab runtime. Interleave hooks live only on `InstrumentedOwnershipStore` (test fixture subclass).
4. **DiagAdapter:** constructor requires `ownershipStore` (no default).
5. **Verdicts:** `a22_runAuto_alone_is_PASS` asserts real PASS; ownership FAIL cannot hide behind overall INCONCLUSIVE.

## Tests (executed)

```
bash scripts/test_cognitive_shadow_runtime_jvm.sh
→ COGNITIVE_SHADOW_RUNTIME pass=75 fail=0 inconclusive=0 dispatch=0
→ G2_NEGATIVE_PASS ×3

bash scripts/test_cognitive_core_runtime_contract_jvm.sh → PASS
bash scripts/test_cognitive_ownership_bypass_jvm.sh → PASS probes=7
bash scripts/test_lab_cognitive_contract_gate_jvm.sh → 23/23 PASS
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
→ TASK_OWNED_REASONING_GATE_PASS checks=20
→ STAGE_C_HARDENING_AUDIT_PASS failures=0
→ STAGE_C_RESIDUAL_HARDENING_PASS failures=0
→ TASK_OWNERSHIP_CONTRACT_PASS checks=16

bash scripts/test_lab_cognitive_memory_v3_jvm.sh → LAB_COGNITIVE_MEMORY_V3_PASS
bash scripts/test_lab_cognitive_stress_jvm.sh → LAB_COGNITIVE_STRESS_RUNNER_PASS checks=30 android_dispatch=0

git diff --check → clean
git diff 459f5c9f -- app/src/main → empty

/usr/local/bin/gradle :app:compileLabKotlin :app:compileDiagnosticsLabKotlin → BUILD SUCCESSFUL
/usr/local/bin/gradle :app:assembleLab → BUILD SUCCESSFUL
  applicationId=io.jarvis.mobile.lab versionCode=7 versionName=0.7.0-dev-lab
  apksigner: Android Debug (v2) SHA-256 4709a531… (VM key — not for owner install)
```

Logs: `artifacts/lab/a2stab_*.log`.

## Owner build recipe (FUNCTIONAL Lab — real voice route)

| Item | Value |
|------|--------|
| Gradle task | `:app:assembleLab` (or `bash scripts/build_lab.sh`) |
| Variant | buildType `lab` (`initWith(debug)` + `applicationIdSuffix = ".lab"`) |
| Package | `io.jarvis.mobile.lab` |
| versionCode | **7** (`defaultConfig`; Lab keeps 7; diagnosticsLab bumps to 12 separately) |
| versionName | `0.7.0-dev-lab` |
| minSdk / targetSdk / compileSdk | 26 / 37 / 37 |
| Manifest voice surface | `MainActivity` + `VoiceForegroundService` + `RECORD_AUDIO` from **main**; Lab overlay adds diagnostic activities only |
| Not the functional APK | `:app:assembleDiagnosticsLab` → `io.jarvis.mobile.diagnostics.lab` (Memory V3 / Cognitive Shadow UI only) |

### OWNER fingerprints

- Read in `app/build.gradle.kts` via `envOrProperty("JARVIS_LAB_OWNER_DEVICE_SHA256")` / `JARVIS_LAB_OWNER_ACCOUNT_SHA256` (env or Gradle `-P`).
- Lab buildType writes them into `BuildConfig.OWNER_DEVICE_SHA256` / `OWNER_ACCOUNT_SHA256` (lowercased).
- Runtime: `OwnerGate` (`app/src/main/.../OwnerGate.kt`) — if either blank → `Mode.ENROLLMENT_ONLY` (Android actions blocked); both set → `LOCKED` and constant-time compare to device/account fingerprints.
- Missing hashes ⇒ enrollment-only Lab, **not** a substitute insecure owner-bound APK. Never commit hashes.

### Signing (lab variant)

- No custom `signingConfigs {}` block in `app/build.gradle.kts`.
- `lab` uses `initWith(getByName("debug"))` → AGP default **debug** signing config.
- Keystore resolution: `$HOME/.android/debug.keystore` (created by Android tooling if absent). On Windows owner PC: `%USERPROFILE%\.android\debug.keystore` unless a private Lab release keystore is configured outside this repo.
- VM `assembleLab` here is **build-sanity only** (wrong key for updating an owner-bound install). Owner signs/builds on `D:\JarvisBuild` after verifying this branch on GitHub.

## Remaining risks (NON-BLOCKER)

- Within one store, concurrent `issue` still supersedes (intentional production semantics).
- Stress / Memory V3 bind on `production` sequentially in their harnesses.
- Owner-bound APK + Samsung device behavior: **не проверено** in this VM.

## BLOCKER list

None found after verification.

## НЕ ПРОВЕРЕНО

- Owner-signed APK on `D:\JarvisBuild`
- Samsung Galaxy A52 device run (see `SAMSUNG_TEST_PROTOCOL.md`)
- GitHub Actions
