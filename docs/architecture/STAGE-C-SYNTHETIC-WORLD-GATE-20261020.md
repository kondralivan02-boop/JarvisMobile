# Stage C: synthetic diagnostic observations must not ground goals

2026-10-20. Base: `b8855734fe4f230c0d841095689ee6cbc739801a`. Lab-only, OFF by default.

## Verified code-level defect

`GoalReasoningCore.propose` treated `SYNTHETIC_DIAGNOSTIC` as current device state
alongside `DEVICE_ADAPTER`. `CognitiveVolumeMeaningPort.inspect` also accepted
synthetic world facts as a source for a volume goal candidate.

A synthetic test fixture could therefore supply a precondition or an
"already observed" goal without any Android observation. These modules are
experimental and have no live Android dispatch, but keeping this equivalence
would be unsafe at the eventual integration boundary.

## Change

Both existing components now admit only `DEVICE_ADAPTER` facts for their
respective planning/grounding operations. Synthetic and MEMORY_OR_MODEL facts
are never promoted to observed state. They may still exist as input data
and in isolated fixtures; they do not grant evidence or execution rights.

Tests cover synthetic-only preconditions, synthetic-only goal satisfaction,
mixed synthetic/device world facts, and rejection by the volume meaning port.
No new planner, memory, action route, owner or new API is introduced.

The `DEVICE_ADAPTER` enum remains a **caller-provided source label, not a
cryptographically authenticated observation**. A future trusted runtime adapter
must supply fresh native observations and independently re-check STOP,
authorization and Android state. This patch does not implement that adapter.

## Host reproduction

```bash
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
git diff --check
```

The Stage C script needs the pinned shadow commit in the local Git object
database. Android build, physical device accuracy and Android action execution
are not proven by JVM fixtures. Do not run GitHub Actions.
