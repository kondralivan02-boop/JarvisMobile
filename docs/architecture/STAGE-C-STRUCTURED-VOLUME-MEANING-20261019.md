# Stage C: structured user meaning to symbolic volume goal (Lab only)

2026-10-19. Narrow implementation aligned with `Jarvis_Cognitive_Core_Roadmap(1).md` (the accompanying PDF is a visual rendering of v1.0) and the current A–H `JARVIS_MASTER_ARCHITECTURE_HANDOFF.md`. No changes to CELL's planned functions, API, quota, toggle, storage or independence. No change to neural weights.

## Scope

`CognitiveVolumeMeaningPort` accepts an already-inspected `TaskContinuityBridge.Verdict.Continuity`, bounded structured meaning fields corresponding to `TaskContext.Meaning`, and caller-supplied read-only observations of `audio.media.volume.index` and `audio.media.volume.max`.

It supports one explicitly structured case: USER_TURN `downSteps in 1..10`. It derives a typed `GoalReasoningCore.Goal` for a volume-index decrease from fresh noncontradictory volume facts and uses the **existing** symbolic capability ID `audio.media.set_volume`. It does not parse speech, generate a percent volume action, infer an Android operation, or dispatch anything. The meaning and observation source labels remain caller-supplied, not authenticated. The caller must revalidate task and Android observations at a trusted native boundary before any future execution. No new permit or task ownership is introduced.

The experiment rejects a missing step count, any nonempty `conditions`, `negations`, `order`, or `unsupported` slots, outdated task generation/revision/STOP, MODEL/CELL origin as a user command, stale/untrusted volume observations, conflicting or invalid levels. This deliberately supports **one** complete narrow input instead of quietly erasing meaning. It does not claim general semantic understanding.

`LIVE_INTEGRATION_ENABLED=false`; `runtimeEntry()=Disabled`. No production caller; no new Android path.

## Verification

Locally executed Kotlin/JVM 21/21 checks against compiled existing Kotlin classes and the real pinned `TaskContext` type. The script in the repository compiles this contract together with the existing real source set and pinned Grok-branch `TaskContext` (SHA 778af131, blob ee8a6ff...), then executes the previous two test mains plus this new test main:

```bash
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
```

**Not performed:** full checkout script execution, Gradle Android build, real device test, true Android provenance, inference of LocalBrain weights, memory persistence or CELL auditing tests.

## Future limits

- Existing `LocalBrainGoalAdapter` also covers narrow volume examples. Reconcile the supported slot-to-capability contract before joining branches; do not introduce a second capability catalog or execution route.
- The new symbolically predicted volume index is not necessarily representable by `Action.SetVolume(percent)`. No action binding is produced.
- Generic conditions, negations and order require explicit interpretation with provenance; until then, reject them.
- CELL remains governed by its own roadmap and existing module contracts. Larger on-disk quotas are a **future design decision** requiring storage limits, encryption, user deletion, recovery, and performance tests. The earlier v1.0 5 MB proposal must not be silently replaced by 1 GB or 10 GB now.
