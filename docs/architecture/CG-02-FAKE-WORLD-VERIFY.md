# CG-02: Fake-world observe → propose → gate → dispatch → verify

**Status: implemented in an isolated Lab research branch, not connected to the running JarvisLab.**

**Inputs:** typed `GoalReasoningCore.Goal`, a bounded set of pre-reviewed capability descriptions, a test-only `FakePort`, a per-task identity and a cancellation predicate. There are no hardcoded natural-language command strings in the runtime component and no access to CELL or NeuroVoice.

**Files:**
- `app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/FakeWorldReasoningCycle.kt` (Lab-only Kotlin coordinator for fake-world simulations)
- `tests/kotlin/FakeWorldReasoningCycleTest.kt` (deterministic synthetic fake phone)
- `scripts/test_cognitive_fake_world_jvm.sh` (portable host test runner)

### Actual execution contract

1. Read a fresh **synthetic** snapshot, propose a plan via CG-01's bounded symbolic search.
2. Select only the next proposed step, then pass it through the fake policy preflight. Simulated owner confirmation metadata does **not** substitute for an authenticated Android confirmation ticket.
3. Re-observe immediately before dispatch. If the simulated state changed, discard the old plan and replan, at most twice. The fake dispatch method independently checks the snapshot epoch again to cover a change after the pre-dispatch readback.
4. After an accepted fake dispatch, re-observe. Count a simulated step only if the readback contains the expected fresh effect from the fake adapter. An accepted dispatch, a model statement, a predicted effect and a stale observation are **not** proof.
5. Never automatically repeat an accepted but unverified action. Stop with `UNVERIFIED_EFFECT`. Stop also on policy denial, missing confirmation, worker failure, STOP/cancellation, unsafe or unattainable plan, contradictory observations, resource limit or repeated context drift.
6. Replan from fresh observed state after each observed effect instead of continuing an old action list blindly. At most four fake action attempts per current task.

**No real execution:** the `FakePort` interface only supports tests here. It is not wired to `AgentRuntime`, `AgentOrchestrator`, `ActionEngine`, `OwnerGate`, `TaskEvidenceLedger`, actual Android observation, or CELL. `Source.DEVICE_ADAPTER`, `Preflight.CONFIRMED_FOR_THIS_STEP` and `Dispatch.ACCEPTED_UNVERIFIED` are test-supplied labels, not attestations. A developer cannot infer any real permissions, Android state or successful operation from the fake `Result`. `realDeviceVerified` is always false.

**Important scope restriction:** this fake cycle is a research demonstrator and is **not** a second production executor. Before any approved integration, map the `FakePort` concepts to the **existing** Android gate and evidence infrastructure. Verification must be performed against actual fresh state, not predicted effects. The operation-bound confirmation gate must validate the current owner, target, permissions and cancellation epoch at native dispatch. The fake simulator does not solve native TOCTOU, process death, accessibility state loss, delayed asynchronous callbacks, or power-loss recovery.

### Reproducible host verification

```bash
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
```

The first runs the unchanged CG-01 foundation. The second compiles **the same real Lab CG-01 source** plus this Lab fake-cycle source and its synthetic test. It uses only local `kotlinc` and `java` and does not open files containing user data or access a device. Test scenarios include a three-step composed plan, shortened plan, user forbidding a mutation, no-operation result, denied permissions, missing and simulated confirmations, `STOP` before and after dispatch, accepted but absent effects, model-only/stale claims, contradictions, duplicate fake attempts, unexpected preflight mutation, bounded replans, post-preflight TOCTOU, failed/blocked dispatch and input bounds.

**JVM PASS != Android compile != A52 runtime PASS.** This is a deterministic toy phone with declarative effects, not a demonstration of natural-language understanding or Android automation.

### Next engineering gate (CG-03, requires coordination)

Before any real device wiring: threat-review the fake port for source-forgery, require immutable typed operation receipts from existing `TaskEvidenceLedger`/`CompletionVerifier`, bind every step to an operation-specific owner authorization, explicitly review side effects, and verify `STOP`, cancellations, retries and task identification. Isolate behind a Lab-only feature flag **OFF by default**; do not change Stable Mobile, CELL, NeuroVoice, signing or installed APK. Then run actual `assembleLab`, `lintLab` and the Galaxy A52 user-approved manual matrix.
