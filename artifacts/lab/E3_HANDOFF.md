# Э3 Handoff — after Э2.1 Runtime Shadow Fix

**From:** `experiment/lab-cognitive-e2-1-runtime-shadow-fix-20261019`  
**Parent Э2 HEAD:** `ab9829c7d17336283729a670ec389b247dade3c8`  
**DEVICE VERIFIED:** NO (owner must run v12)

## What Э2.1 fixed (vs PARTIAL Э2)

1. `matchLocal` / meaning pipeline observes **existing** TaskContext meaning only (no phrase parse; no TaskContext.begin/cancel inside observe).
2. `sessionGeneration` / `worldEpoch` from installed providers or **UNAVAILABLE** (no hardcoded 3L / worldEpoch=9).
3. Synthetic world marked `SYNTHETIC_DIAGNOSTIC` (GoalReasoningCore.Source + port Provenance).
4. `CognitiveShadowPort.verifySeen` — adapter Seen is untrusted until currency re-check.
5. Derived cognitive/ledger ids (legacy 901/7000 ID_ALIAS reproduced + fixed).
6. Real latch windows for STOP-during-reasoning and cancel-during-transfer; miss → INCONCLUSIVE.
7. Real `MockShadowActionConsumer` attempts+refusals (not tautology).
8. diagnosticsLab versionCode **12**.

## What Э3 must do

1. Owner-approved path from VerifiedSeen → existing ActionEngine candidate (still OwnerGate + AndroidOperationAuthority) — or keep forever read-only.
2. A52: install v12, «Э2.1 SHADOW (авто)», paste report; confirm race probes `windowHit=true`.
3. Optional: trusted device VolumeFactsProvider (AudioManager) — separate from synthetic diagnostic.
4. No auto-merge; no PR without owner; Lab versionCode 7 stable.
5. Protected components (OwnerGate / production ActionEngine / CELL / NeuroVoice) — BLOCKED if change required.

## Residual risks

- Direct `GoalReasoningCore.propose` still exists in lab helpers; cannot become VerifiedSeen without owned path + verifySeen.
- `SYNTHETIC_DIAGNOSTIC` is accepted by GoalReasoningCore/VolumeMeaningPort for Lab planning only; EvidenceReview/StepHandoff still require DEVICE_ADAPTER.
- Production never installs Lab adapter/providers → observe stays Disabled/Unavailable.
- LRU event replay remains IsolatedCognitiveCycle concern, not CognitiveShadowPort.
