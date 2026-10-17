# CG-02: epoch consistency before fake-world dispatch

**State: experimental Lab-only research fix, not enabled in JarvisLab.**

Independent review on `5d4d4dfafa0c602d3eb01ff3a8a232588ba10307` exposed an asymmetry: a same-epoch different-facts snapshot **after** dispatch was rejected, but an equally contradictory snapshot **before** dispatch was accepted as drift and used to replan. The user-supplied review gave two concrete scenarios and one additional combined clock/epoch issue.

## Confirmed failure and change

1. Same epoch with different observations during preflight used to enter replan. A synthetic test first observed `ui.screen=home` at epoch 20 and then `ui.screen=details` at epoch 20. Before the fix the test returned `SIMULATED_ALREADY_OBSERVED` even though its generation contract had been violated. **Fix:** if epoch is unchanged, all observations, including timestamps, must be identical, otherwise `STALE_SNAPSHOT` with zero dispatches, zero replans.
2. A synthetic prerequisite inserted by an adapter without advancing epoch was formerly eligible for use by a newly proposed action. **Fix:** the same consistency gate rejects the rewritten snapshot before a new plan can be synthesized.
3. If epoch increased while the recorded observation aged beyond its freshness window, the loop attempted replanning, often ending in `NO_SAFE_PLAN` rather than marking the snapshot stale. **Fix:** a higher epoch is accepted for replanning only if at least one fresh device-labelled observation exists; otherwise `STALE_SNAPSHOT`.
4. Test adapters may return a mutable observation list shared with their previous snapshot. **Fix:** copy the list at each read boundary so in-place changes cannot rewrite an earlier snapshot and evade comparisons.
5. Higher epoch with only `MEMORY_OR_MODEL` observations cannot trigger a new plan. **Fix:** fail closed with `STALE_SNAPSHOT` rather than treating memory/model content as current device evidence.

Legitimate higher-epoch drift with fresh device-labelled observations still replans. Unchanged epochs with unchanged content still proceed to the existing freshness and precondition checks. Post-dispatch check (`after.epoch > immediatelyBefore.epoch`) is unchanged.

## Verification

Run:

```bash
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
```

The latter now includes `CognitiveEpochConsistencyTest.kt`. This test checks same-epoch rewritten goal, forged precondition, aged observation with advanced epoch, legitimate drift positive control, metadata-only rewrite, mutable-list aliasing, model-only new epoch, and no dispatch on invalid snapshots. These are JVM *synthetic* tests, not verified Android observations.

## Remaining limits

- `GoalReasoningCore.Source.DEVICE_ADAPTER` and `World.epoch` are still untrusted labels provided by a fake port. Only a future native trusted Android observation adapter can assign real epochs and provenance.
- The test only enforces consistency within this single process-local cycle. It is **not** an authority, durable event log, global monotonic clock, or proof of UI state. Two different real operations outside this fake cycle may race and are not serialized here.
- A malicious provider able to forge both contents and monotonically increasing epochs can still lie. A future real integration needs operation-bound OwnerGate/permission/confirmation enforcement and fresh independent effect observation at dispatch and reply boundaries.
- CELL, NeuroVoice, stable JarvisMobile, working JarvisLab and installed APK are untouched. No Android build, A52 test, real command execution, or security completion is claimed.
