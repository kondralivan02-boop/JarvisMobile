# Stage C task continuity bridge

**Date:** 2026-10-19. **Scope:** isolated Lab JVM contract. No APK, no production caller.

The owner master handoff defines stages A–H. This step stays at stage C: a typed read-only record of task identity, cancellation, and an existing result snapshot. It does not connect to AgentRuntime, OwnerGate, ActionEngine, CELL, or the voice runtime.

## What was compared, and not merged

| Source | SHA | Identity it already has | Not used as |
|---|---|---|---|
| TaskContext on `experiment/grok-voice-clarification-fixes-20261019` | `778af13155108e2600795cd54cacfead420d5f61` | one shadow `taskId`, `requestGeneration`, `cancellationEpoch`, meaning `revision`, origin `USER_TURN` / `MODEL` / `CELL`; `authorityGranted` is always false | the user-task owner. The class is a process-local mutable slot and is not copied onto this branch |
| LocalBrainGoalAdapter on `experiment/lab-neural-readonly-handoff-20261018` | `04f73e2d230b2c4c29a4abe1f6df2238313b0d2b` | one `taskId` into `CognitiveStepHandoff`; `expectedEpoch` / `currentEpoch` are cancellation epochs; world epoch stays on `GoalReasoningCore.World` | a result or a permission. A model `Proposal` stays a hypothesis and is not accepted here |
| CG-06 `IsolatedCognitiveCycle.Identity` | `f07601946eb88014e5ee5736509218f31782bfaf` | distinct `cognitiveTaskId` and `ledgerTaskId`, `sessionGeneration`, `cancellationEpoch`, `worldEpoch` | a second planner. This bridge does not call `run` |

`TaskFlowCoordinator.Request` has `route` and `cancellationEpoch` and no task id. It is not given one, and `run` is not called, because that call takes a dispatch lambda.

Compatible to pass through: a shared cancellation epoch, and a `TaskEvidenceLedger.Snapshot` whose id is the existing ledger id. Not compatible to collapse: shadow task id, cognitive task id, ledger task id, request generation, session generation, meaning revision, and world epoch. The bridge rejects aliasing and keeps each field.

## Contract

`TaskContinuityBridge.inspect` is a pure function. `LIVE_INTEGRATION_ENABLED` is false and `runtimeEntry()` is `Disabled`. A `Continuity` value can build the existing `IsolatedCognitiveCycle.Identity` and `CognitiveEvidenceReview.TaskRef`. `resultConfirmed`, `taskCompleted`, `deviceEffectVerified`, `androidDispatched`, and `authorityGranted` are false. A confirmation claim, a model or CELL origin attached to `STATE_CONFIRMED`, or typed evidence that disagrees with the ledger is rejected. Cloud ledger snapshots are rejected for **every** status (`CLOUD_ROUTE`), including `RUNNING` and `RETURNED_UNVERIFIED`. The existing runtime ledger remains responsible for any cloud diagnostic status; this read-only bridge must not treat it as local continuity.

## Reproduce

```bash
bash scripts/test_cognitive_task_continuity_jvm.sh
bash scripts/test_cognitive_attention_gate_jvm.sh
bash scripts/test_cognitive_evidence_review_jvm.sh
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_step_handoff_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
bash scripts/test_cognitive_isolated_cycle_jvm.sh
git diff --check
```

## Meaning revision preflight (isolated continuation)

`TaskContext.clarifyMeaning` increments `MeaningToken.revision` without changing the shadow task ID, cancellation epoch, or request generation. Previous `TaskContinuityBridge.inspect` accepted the old `ShadowRef.meaningRevision` after such a clarification. The Lab-only input now requires `currentMeaningRevision` sampled by the caller from the current meaning token, and rejects mismatches as `STALE_MEANING` before handing out continuity metadata. This is a caller-declared consistency guard, **not** authentication, Android permission, or a new owner of the task. No production caller exists. A future caller must re-read fresh `TaskContext.meaning` before constructing the input and must not substitute world epoch or session generation for the meaning revision.

## Handoff freshness after inspection (isolated continuation)

`Continuity` is a frozen read-only result. Previously `handoffObservedCancellationEpoch` returned the captured expected epoch, not a fresh observation, so a STOP after `inspect` was invisible to callers using that field. The snapshot-valued property is removed. Callers must supply separately sampled current cancellation epoch, session generation, request generation, meaning revision, and active state to `handoffIfCurrent`; it returns `null` when any value differs. The return value is metadata only, not proof of a device state or a permission; the existing native authority and cancellation path must still revalidate immediately before an actual Android action. No production caller is added.
