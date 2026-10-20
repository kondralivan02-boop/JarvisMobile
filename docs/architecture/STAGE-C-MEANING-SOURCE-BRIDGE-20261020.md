# Stage C: source-anchored meaning bridge (2026-10-20)

Branch: `experiment/stage-c-meaning-source-bridge-20261020`.
Base: `5b16a188d6749e1aa452b9fe0f1dfbf27fee124a`. Read-only JVM/Lab preflight, no voice or production integration.

The existing `CognitiveVolumeMeaningPort` already supports a *narrow*
`MeaningFields.downSteps` to `GoalReasoningCore.Goal` volume reduction.
Its input is caller-supplied. It is therefore not sufficient to claim that
the proposal comes from the current user's actual meaning token.

`CognitiveMeaningSnapshotBridge.inspectCurrent` **does not add another
planner**. It retrieves `TaskContext.meaning(token, epoch)` from the
process-local slot, checks task ID / generation / epoch / meaning revision
against existing `TaskContinuityBridge` identity, requires user-turn origin
and checks the same token again after calling the existing narrow port.
It fails closed on stale, superseded, closed or invalidated source tokens.
It never grants permission, dispatches Android work, changes CELL, installs
a model, or connects to AgentRuntime. It does not persist or reconstruct text.

The port still rejects unresolved conditions, negations, ordering, unsupported
terms and missing quantities. This is **not** a generic semantic parser or
a proof of trusted Android observations. A `Source.DEVICE_ADAPTER` enum is
only a caller-provided label. Native authorization, actual observation and a
fresh recheck at the execution boundary remain future separate gates.

Reproduce in the full checkout with the pinned shadow commit available:

```bash
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
git diff --check
```

The test adds ten isolated cases covering current clarification, stale
revision/task/generation/epoch, MODEL/CELL provenance, closed task and
no-authority results. The host test has synthetic Android observations and
cannot validate real Android runtime. Android assemble and Samsung testing
are separate; live integration remains OFF.
