# A2.2 Handoff — TaskOwnership isolation

**Branch:** `fix/lab-cognitive-shadow-a2-2-ownership-isolation-20261020`  
**HEAD (docs):** `26feb9dd842e2b80a9f0bf3de354328331635a3a`  
**HEAD (fix):** `85231ced959fd0f4b3da6e91944dfb697f14fdcf`  
**Parent / base (A2.1):** `9ebeac0f4527119995c9a95e9ff371ca079bb059`  
**PR:** none (owner: do not open)

## STATUS

| Gate | Result |
|------|--------|
| COMMITTED | YES |
| TESTED | YES |
| ANDROID COMPILE | YES (`compileDiagnosticsLabKotlin`, `compileLabKotlin`) |
| BUILT APK | NO |
| DEVICE VERIFIED | NO |

## Ownership analysis (process-wide before fix)

| Symbol | Shared state | Used by |
|--------|--------------|---------|
| `TaskOwnershipContract.live` + `nextOwnerGeneration` | **process-wide singleton** | `TaskOwnedReasoningGate.bindOwnership` / `propose*` / `reveal*` via `issue`/`liveOwner`/`cancel` |
| `TaskOwnedReasoningGate` | object (stateless API) but always called production contract | `CognitiveCoreRuntimeContract.runOwnedVolumeDemo` |
| `CognitiveCoreRuntimeContract` | object; no own live slot | `CognitiveShadowDiagAdapter.observe` |
| `CognitiveShadowLabAdapter` / DiagAdapter race latches | already instance-scoped (A2.1) | runAuto vs production |

**Conflict reproduced (A2.1 residual):** concurrent production `CognitiveShadowLabAdapter` observe and Isolated `CognitiveShadowDiagAdapter` observe both called `TaskOwnershipContract.issue` on the same live slot → mid-reasoning `CANCELLED_DURING_REASONING` / `NO_OWNER`. Confirmed again by `a22_forced_same_store_conflict_is_reproduced_then_isolated` (same-store supersede still works by design).

## Fix (lab-only)

- `TaskOwnershipContract.Store` — per-realm `live` + generation; `production` is the default realm.
- `withStore(store) { … }` ThreadLocal for the active realm during observe.
- `CognitiveShadowDiagAdapter(ownershipStore)` wraps observe in `withStore`.
- `LabCognitiveShadowRunner.IsolatedDiag` uses a **private** `Store()`; LabAdapter keeps `production`.
- `Binding.store` + `ownershipRejection` compare live owner within the binding’s store.
- One-shot issue latches (outside store lock) for deterministic JVM interleave.
- `src/main` untouched.

## Tests (commands + results)

```
bash scripts/test_cognitive_shadow_runtime_jvm.sh
→ COGNITIVE_SHADOW_RUNTIME pass=74 fail=0 inconclusive=0 dispatch=0
→ G2_NEGATIVE_PASS ×3

full A2/G2 regress (26 scripts incl. ownership bypass, TaskContext,
stage_c ownership contract, cancellation, clarification, task-flow,
authority, voice shadow, intent, stress, Memory V3, …)
→ SUMMARY pass=26 fail=0

git diff --check → clean

/usr/local/bin/gradle :app:compileDiagnosticsLabKotlin → BUILD SUCCESSFUL
/usr/local/bin/gradle :app:compileLabKotlin → BUILD SUCCESSFUL
```

A2.2 probes: prod-first / diag-first issue interleave with real LabAdapter + `runAuto`, STOP, diag-STOP, rebind, same-store supersede, separate stores.

## Remaining risks

- Within a **single** store, concurrent issues still supersede (intentional production semantics).
- Other Lab runners (stress / Memory V3 / IsolatedCognitiveCycle) still use the production store by default; they are sequential in their own harnesses.
- No public production adapter identity getter (unchanged; behaviorally proven).

## НЕ ПРОВЕРЕНО

- BUILT APK, DEVICE VERIFIED, GitHub Actions
