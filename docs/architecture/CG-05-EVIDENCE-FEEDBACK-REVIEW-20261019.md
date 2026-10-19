# CG-05 / Stage C: evidence → Cognitive Core, read-only review

**Date:** 2026-10-19. **Scope:** experimental Lab branch only. No production wiring.
The approved master architecture A–H is unchanged. This adapter is a typed,
stateless connection, NOT another task store, planner, authorization gate,
Android executor or evidence classifier.

## Input contracts already present

- `TaskEvidenceLedger.Snapshot`: bounded, in-process diagnostic task outcome,
  action receipt counts and timestamps. `ledgerTaskId` belongs to the ledger,
  NOT automatically to `TaskContext.taskId`/`VoiceTaskTrace` or a cognitive task.
- `CompletionVerifier.local()` / `LocalActionEvidence.classify()`: existing
  local action evidence classifier. It distinguishes typed action returns from
  unverified dispatch. Its strings are not cryptographic proof of provenance.
- `GoalReasoningCore.Goal/World/Capability`: pure symbolic reasoning; source
  labels are caller-supplied and cannot attest the Android device.

`CognitiveEvidenceReview.inspect()` consumes an explicit pair of cognitive and
ledger task IDs, one captured cancellation epoch, current monotonic timestamp,
ledger snapshot, goal, world revision, observation and existing capability list.
Outputs are advisory only: WAITING, AWAITING_CONFIRMATION, STOP_*,
NEEDS_OBSERVATION, GOAL_OBSERVED_CANDIDATE, NEXT_PLAN_CANDIDATE, NO_SAFE_PLAN,
or REJECTED. All outputs have `authorityGranted=false`,
`deviceEffectVerified=false`, `taskCompleted=false`.

## Fail-closed behavior

- STOP, blocked or failed ledger statuses prevent new plans.
- `RUNNING` / `WAITING_CONFIRMATION` never dispatch or replan.
- `RETURNED_UNVERIFIED` always requires fresh observation, even when some cloud
  action receipts are `STATE_CONFIRMED`. One action never closes a multi-step task.
- `STATE_CONFIRMED` from the existing local ledger is only eligible for advisory
  re-observation when it carries a coherent typed receipt and valid time bound.
  It is **not** an independent native attestation.
- Missing/mismatched ledger ID, cancellation epoch, stale world, foreign source,
  duplicate capability IDs, contradictory observations, partial receipts, or
  invalid action counts fail closed.
- Candidate plans contain symbolic capability IDs only; no `ActionEngine` call.
- `active()` is rechecked after potential planning work. No memory or model can
  manufacture an operation-bound permit from a diagnostic snapshot.

## Test levels and limitations

Run the actual-repository host test:

```bash
bash scripts/test_cognitive_evidence_review_jvm.sh
```

This compiles **actual** `TaskEvidenceLedger`, `CompletionVerifier`,
`LocalActionEvidence`, `VoiceTaskTrace`, `Action`, `GoalReasoningCore`, adapter
and the test. The scenarios are entirely fake actions and caller-supplied worlds;
passing this does NOT prove real Android readback.

**2026-10-19 authoring environment:** Kotlin 1.9/JRE21 compiles and runs
38/38 of the contract cases against API-compatible fixture stand-ins for the
existing modules. **The full actual-repository host test has not been run in
this environment:** no working Git checkout; direct GitHub DNS fails. It must
be run before integration. Android Gradle, lint, APK and device tests NOT RUN.

Integration remains explicitly OFF. Future production wiring (Stage G) needs
separate owner authorization, verified source attribution and current-world
sampling, operation-bound owner gate, STOP/lifecycle checks, and A52 testing.
