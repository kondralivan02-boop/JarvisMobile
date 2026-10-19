# Stage C: owned reasoning gate (Lab only)

**Date:** 2026-10-19. **Base:** `codex/stage-c-owner-contract-20261019` @ `854d3969929ef2669534a515931e2951c1396beb`.

Master A–H stage C: typed links between existing cognitive contracts. No stage G wiring. `LIVE_INTEGRATION_ENABLED=false` on the ownership envelope and the owned gate. No AgentRuntime, OwnerGate, ActionEngine, CELL or voice-runtime changes.

## Audit of `TaskOwnershipContract` on `854d3969`

Reproduced on that SHA before the fix (`tests/kotlin/TaskOwnershipContractAuditTest.kt`):

| Defect | Expected | Actual |
|---|---|---|
| Re-bind leaves two live owners | Previous binding is not live | Both `current(...)` true |
| `requestGeneration` omitted | Identity/current include it | Field and check absent |
| No cancel API | STOP can drop the live owner | No cancel/release method |

Authority was already closed: `authorityGranted=false`, `LIVE_INTEGRATION_ENABLED=false`.

## Gap

`LocalBrain` is not on this lab branch. The live Stage C chain is:

`TaskContext.Meaning` (pinned `778af131`) → `TaskContinuityBridge` → `CognitiveVolumeMeaningPort` → `GoalReasoningCore.propose`.

`TaskOwnershipContract.issue` existed but was not consulted before `propose`. A typed candidate could be planned after cancellation, clarification, request replacement or a second bind.

## Implementation

1. `TaskOwnershipContract` keeps one live binding, records `requestGeneration`, supersedes on re-issue, and exposes `cancel` / `restart` / `liveOwner`.
2. `TaskOwnedReasoningGate.bindOwnership` issues that owner from Continuity + volume Candidate.
3. `proposeIfOwned` calls the existing `GoalReasoningCore.propose` only while the same binding is live and current.

Distinct ids stay distinct: shadow, cognitive, ledger, request generation, session generation, meaning revision, cancellation epoch, world epoch. Model/CELL origin cannot own a decision.

## Reproduce

```bash
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
bash scripts/test_cognitive_task_continuity_jvm.sh
bash scripts/test_cognitive_attention_gate_jvm.sh
bash scripts/test_cognitive_evidence_review_jvm.sh
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_step_handoff_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
bash scripts/test_cognitive_isolated_cycle_jvm.sh
git diff --check
```
