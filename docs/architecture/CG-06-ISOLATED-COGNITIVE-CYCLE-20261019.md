# CG-06 isolated cognitive cycle

**Date:** 2026-10-19. **Scope:** experimental Lab JVM contract only. No APK, no Gradle assemble, no production caller.

The owner master architecture handoff defines stages A–H. This cycle stays at stage C: isolated typed attention, proposal, and evidence review. It does not connect to AgentRuntime, OwnerGate, ActionEngine, or the voice runtime, so it is not stage G. Model output, CELL memory, and reasoning results grant no authority. ADR-002 §8 names CG-05 as opt-in Lab integration, which is a different use of the name than the CG-05 evidence-review note. Budgets stay 4 steps, 0 re-executions, 32 events per scope, and 8 stored feedback records.

## Component map

| Piece | Role in this cycle | Not used for |
|---|---|---|
| `CognitiveAttentionGate` | IGNORE / OBSERVE / DELIBERATE on bounded metadata | microphone, model, STOP execution |
| `GoalReasoningCore` | symbolic plan from an explicit goal and world | speech understanding, device proof |
| `CognitiveStepHandoff.inspectReadOnly` | first-step proposal; `runtimeEntry()` stays `Disabled` | ActionEngine, permits |
| `CognitiveEvidenceReview` | ledger + world feedback | task completion, authorization |
| `TaskEvidenceLedger.Snapshot` | caller-built diagnostic input | mutators; they stamp `nanoTime` |
| `CompletionVerifier.local` | one typed action result | whole-task success |
| `FakeWorldReasoningCycle` | left unchanged as the CG-02 fake dispatcher | this cycle does not call it, because its port dispatches |

`IsolatedCognitiveCycle` is the only new type. A second attention gate, planner, ledger, or verifier was not added.

## Clock

The cycle accepts one `nowMs`. It does not call `System.nanoTime` or `SystemClock`.

D1, unchanged production code: `TaskEvidenceLedger` stamps `System.nanoTime()/1_000_000` (monotonic). `CognitiveAndroidVolumeObservation` stamps `SystemClock.elapsedRealtime()` at the handoff `nowMs` and at `nativeSample` (boottime). `CognitiveEvidenceReview` compares both kinds of stamp to one `nowMs` inside a 5 second window. After suspend, those clocks diverge, so no single `nowMs` can accept both. Later integration has to sample one clock on purpose. It must not pass a ledger snapshot and a volume world through this cycle unchanged.

O1, unchanged: the ledger age check runs before the status branch, so a `RUNNING` or `WAITING_CONFIRMATION` snapshot older than 5 seconds is `REJECTED` / `EXPIRED_LEDGER`, not `WAITING` or `AWAITING_CONFIRMATION`.

O2, unchanged inside the review: the epoch recheck compares fields already stored on the review input. This cycle reads the caller epoch lambda again when it builds that input. The review function itself still does not watch a live epoch.

IDs stay separate: cognitive task id, ledger task id, session generation, cancellation epoch, world epoch. STOP records an advisory and does not claim an already-sent Android operation was cancelled.
Event replay history is scoped by cognitive task ID, session generation and
cancellation epoch. A different scope may reuse an event ID. Leaving a scope
does not clear it: returning to that same task, generation, or epoch rejects
an already accepted ID and does not reset its hard budget of 32 accepted event
IDs. Callbacks with stale generation or cancellation epoch are rejected before
they can consume this budget. Coordinator entry points serialize access to this
in-memory state. This is not a persistent cross-process replay store.
`endProcess()` drops memory. `restart()` restores no permit. The number of
retained scopes lasts until that process boundary.

## Reproduce

```bash
bash scripts/test_cognitive_attention_gate_jvm.sh
bash scripts/test_cognitive_evidence_review_jvm.sh
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_step_handoff_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
bash scripts/test_cognitive_isolated_cycle_jvm.sh
git diff --check
```

Host JVM only. Do not run `scripts/build_lab.sh` or any Gradle assemble for this checkpoint. A pass here is not an APK and not a device result.

## Continue without a duplicate

Extend `IsolatedCognitiveCycle` only if the new stage is still read-only. Do not copy `GoalReasoningCore`, `CognitiveStepHandoff`, or `CognitiveEvidenceReview`. Do not point this cycle at `FakeWorldReasoningCycle.run`. Do not raise `MAX_STEPS` above 4. Wire a production caller only in a later, separately authorized change that picks one clock and keeps OwnerGate outside this object.
