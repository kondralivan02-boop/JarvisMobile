# CG-03/2: Native Android volume observation, read-only Lab slice

Status: **implemented on an isolated feature branch, NOT wired into AgentRuntime**. This slice extends CG-03/1 (`CognitiveStepHandoff`) and does not enable autonomous Android actions. It is not the complete CG-03 trust architecture.

## Existing code verified before implementation

- `AgentRuntime.plan()` delegates to `AgentOrchestrator.run()` and `AgentRuntime.executeLocal()` delegates to `AgentOrchestrator.executeConfirmed()`; this integration has not been modified.
- In Lab, `ActionEngine.execute()` canonicalizes an `Action` and passes it to the existing `AndroidOperationAuthority.execute()` before its private native dispatch.
- `AndroidOperationAuthority.requireOwner(Context)` validates the existing OpenAI session and OwnerGate and returns a principal digest. This new read-only component calls that exact existing method, not a new identity store.
- `ActionEngine.setVolume` maps requested percent to the `AudioManager.STREAM_MUSIC` integer volume index and reads back the result; the new observer does **not** call `setVolume()` or `ActionEngine.execute()`.
- `LocalActionEvidence` and `CompletionVerifier` remain the existing completion gates; the observer does not publish `STATE_CONFIRMED`, action receipts, UI or voice replies.

## Added module

`app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveAndroidVolumeObservation.kt`

**Only in Lab's Kotlin source set**, with `LIVE_INTEGRATION_ENABLED = false` and `runtimeEntry() = Disabled`.

`inspectReadOnly(context, taskId, expectedEpoch, targetPercent)`:

1. Reject non-Lab caller, invalid task/percent, old STOP/cancellation epoch and unauthorized owner via **existing** `AndroidOperationAuthority.requireOwner`.
2. Read `AudioManager.getStreamVolume(STREAM_MUSIC)` / `getStreamMaxVolume(STREAM_MUSIC)` / `getStreamVolume(STREAM_MUSIC)` again. Fail closed on torn read, missing service, invalid range, exception, owner transition or cancellation. A fresh owner check is performed after the read.
3. Record *only* observed media-volume index and maximum as typed `GoalReasoningCore.Observation` with the Android monotonic `SystemClock.elapsedRealtime()` timestamp and strictly increasing **capture sequence**. This sequence counts reads, **not Android state changes** or events.
4. Construct a single bounded symbolic `audio.media.set_volume` capability mapped to the existing typed `Action.SetVolume(percent)` and call `CognitiveStepHandoff.inspectReadOnly` with the OS-derived observations, not caller-supplied claimed device facts.
5. Check cancellation/owner again before returning a **non-authoritative** preview. The candidate requests the **existing** native authority gate; it does not trigger a dispatch or consume confirmation.

`readback(context, preview)` independently re-reads AudioManager, requires unchanged task cancellation epoch and owner, a later capture and non-regressed monotonic clock, a 5-second maximum readback window and the exact original index/maximum target. Its `targetCurrentlyObserved` means *the OS setting now equals the target*, not that the cognitive planner caused the change. `actionExecutionProven=false` and `authorizationGranted=false` are invariant. No `TaskEvidenceLedger` state or success speech is emitted.

No CEL(L) memory, LLM text, caller-supplied `Source.DEVICE_ADAPTER` facts, accessibility control, listener, camera, dispatch side effects, permissions, services or manifest entries were added. The code is not reachable through normal UI/voice routes.

## Verification evidence

Reproducible host Kotlin/JVM scripts:

```bash
bash scripts/test_cognitive_goal_core_jvm.sh
bash scripts/test_cognitive_fake_world_jvm.sh
bash scripts/test_cognitive_step_handoff_jvm.sh
bash scripts/test_cognitive_android_volume_jvm.sh
```

The new script compiles the actual `Action.kt`, actual `AgentCommandCancellation.kt`, CG-01 + CG-03 source, and Android API stubs under `tests/fixtures/cognitive-native`. **The Android system services and `AndroidOperationAuthority.requireOwner()` are stubs in this JVM test, not actual owner or device validation.** The test covers actual typed binding, unverified/no-dispatch status, owner loss, STOP, non-Lab execution, unavailable audio, torn reads, invalid target, changed volume range, changed principal, early readback, matching/unmatching observations, stale (>5 s) readback and monotonic captures. Actual JVM checks: 28 CG-01, 49 CG-02, 5 CG-02 safety, 15 CG-02 epoch, 23 CG-03/1 and **32 new CG-03/2** = **152 PASS**. Static shell syntax and whitespace checks are separate.

**Not tested:** Android Gradle/assembleLab, real Android `AudioManager`, real `OwnerGate` execution, Android foreground lifecycle, Samsung Galaxy A52, native audio side effects, APK. No final runtime permission/OwnerGate/confirmation receipt was issued or verified.

## Next integration blockers

- The device volume observation is a narrow, truthful Android API read, but its capture ID is **not a state revision**. It cannot support a broad current-UI/world epoch protocol, and no cross-process authenticated provenance is claimed.
- No action has executed. Target state matching after a potential action does not prove causation. A future native `ActionEngine` dispatch must return an operation-bound receipt, with independent readback and lifecycle cancellation safeguards, before reporting completion.
- `CognitiveStepHandoff.inspectReadOnly()` remains caller-accessible to host tests and takes untrusted observations; **only this new Android adapter** creates OS-derived volume facts. Do not use the generic handoff as a security gate.
- Need Android Gradle build and independent device testing before considering an opt-in Lab-only integration. Feature flag must remain OFF until all security and evidence contracts have device evidence.
- Previous unrelated findings in `LabHearingBackend.kt` (VAD frame length) and `LabCellMemory.kt` (persistence KDoc and safe erase) are still pending.
