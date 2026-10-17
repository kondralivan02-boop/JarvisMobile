# CG-02 Safety Regression Fixes, 2026-10-17

**Scope:** Isolated JarvisLab Cognitive Core CG-01/CG-02 research code. No Android executor, AgentRuntime wiring, CELL or NeuroVoice changes; current installed Lab remains unchanged. No change to user permissions or confirmation gates.

## Four reproduced defects and repairs

1. **Unmodelled capability side effects:** `GoalReasoningCore.propose` previously kept old values for keys listed in `Capability.mutatesKeys` but not in `Capability.predicts`. It could therefore synthesize a subsequent operation on a stale assumed permission/session fact. **Repair:** remove all declared mutated keys from the hypothetical state before applying known predicted values. A regression fails on the original source by synthesizing an unsound two-step plan; a companion positive test still accepts a fully modelled effect.
2. **Evidence expiry during slow preflight:** A clock advance during `FakeWorldReasoningCycle.preflight` could leave an otherwise byte-identical snapshot past its 5-second freshness limit. **Repair:** revalidate the next capability's required observations just before fake dispatch; return `STALE_SNAPSHOT` without dispatch when stale.
3. **Reused post-dispatch snapshot epoch:** A fake adapter could return the expected values under the same old world epoch, causing the loop to accept them as independent action evidence. **Repair:** post-dispatch readback must have a strictly higher epoch; otherwise result is `UNVERIFIED_EFFECT` with no automatic retry.
4. **Rolled-back world generation:** If preflight returned an older epoch, the fake loop treated it like normal drift and replanned from a stale snapshot. **Repair:** reject an epoch decrease with `STALE_SNAPSHOT` rather than replanning.

The four negative fixtures were individually compiled and run against the **pre-fix implementation**. They produced failing JVM assertions. After applying fixes, all four and the positive fixture pass. No user utterances, secrets, real device observations, Android actions or cloud responses appear in these synthetic fixtures.

## Reproducible host checks

```bash
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
```

The second script now also compiles/runs `CognitiveSafetyRegressionsTest.kt`. Expected outcomes: CG-01 **28/28** JVM checks, original CG-02 **49/49** JVM checks, safety regression tests **5/5**. Bash parser validation and Git diff whitespace check are separate checks.

## Remaining trust boundaries

* `Source.DEVICE_ADAPTER`, `world.epoch`, typed capabilities and fake confirmation are **caller-supplied test labels**, not authenticated data. This simulation cannot prove any Android device effect, confirm the owner's identity or issue a trusted receipt.
* The conditional freshness recheck covers a step's declared preconditions. If a future capability omits a vital precondition or side effect, a trusted adapter and safety review remain necessary. There is no automatic inference of all real-world effects.
* An Android integration would require authenticated, operation-bound confirmation, fresh UI/permission checks at native dispatch, real independent post-action observation and cancellation-epoch enforcement. `FakeWorldReasoningCycle` must not become a second production action executor.
* **No assembleLab, lintLab, Android instrumentation, A52 runtime or APK is claimed.** JVM PASS does not mean device PASS.
