# Э3 Handoff — after Э2 Runtime Shadow

**From:** `experiment/lab-cognitive-e2-runtime-shadow-20261019`  
**Parent Э1 HEAD:** `2ae7d23b7e3b52d6f27f19200ddbdf575781840e`  
**DEVICE VERIFIED:** NO

## What Э2 delivered

- Neutral `CognitiveShadowPort` in `src/main` (no `src/main` → `src/lab` dependency).
- Lab adapter `CognitiveShadowLabAdapter` + diagnostic `LabCognitiveShadowRunner` (OFF by default; install only for diagnostics).
- `AgentRuntime.observeCognitiveVolumeShadow` — structured volume hint only (no phrase dictionary); fail-closed; never selects route; never calls ActionEngine.
- Ownership/currency checks (taskId, generations, cancellation epoch, meaningRevision, worldEpoch, USER_TURN origin) before publish.
- Negative JVM gate: unowned `GoalReasoningCore.propose` cannot become `Observation.Seen` via runtime contract.
- E1 cosmetics: `POST_SAFETY` label; scopes/stored=0 explained; parallel-lock limitation text untruncated; diagnosticsLab versionCode **11**.
- JVM: `scripts/test_cognitive_shadow_runtime_jvm.sh` (16 probes) + E1 regressions.

## Propose call-site audit (residual)

| Site | Role | Reaches runtime consumer? | Gate required? |
|------|------|---------------------------|----------------|
| `TaskOwnedReasoningGate` | owned propose | Yes (only owned) | Yes — this IS the gate |
| `CognitiveShadowLabAdapter.rejectUnauditedDirectPropose` | negative audit helper | No — always Rejected | N/A |
| `FakeWorldReasoningCycle` | lab analysis | No ActionEngine | Local only |
| `CognitiveEvidenceReview` | feedback analysis | No Android dispatch | Local only |
| `CognitiveStepHandoff` | binding helper | No authority grant | Local only |
| `MeaningGoalConnector` | meaning→goal demo | No runtime port | Local only |

**Rule carried forward:** no unowned propose result may enter `CognitiveShadowPort` as `Seen`.

## What Э3 must do

1. Decide whether any owned typed proposal may ever become a *candidate* for existing ActionEngine (still behind OwnerGate + AndroidOperationAuthority) — owner approval required.
2. On-device A52: install v11+, run «Э2 SHADOW (авто)», paste report; optionally MEMORY_V3 for PSS trends.
3. Do not treat LRU / LiveState as Android authority.
4. Keep Lab `versionCode` 7 / manifest SHA stable unless a Lab release is approved.
5. No auto-merge to main; no PR without owner request.
6. If live integration needs protected-component changes (OwnerGate / ActionEngine / CELL / NeuroVoice) → BLOCKED with concrete reason, do not widen authority.

## Residual risks

- Direct `GoalReasoningCore.propose` remains callable in lab helpers (documented).
- Shadow path uses demo volume domain only.
- Production variants never install the Lab adapter; live flag stays false.
- DEVICE VERIFIED remains NO until owner runs the APK.
