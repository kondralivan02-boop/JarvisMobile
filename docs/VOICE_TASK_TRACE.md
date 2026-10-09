# Jarvis Lab: voice task evidence / stage 1

**Branch:** `feature/voice-task-evidence-20261009`
**Baseline:** `6a9e9a99ea7ae9ce17f2e7fce20c6e07854c3154`

## Scope
This is a passive, process-local flight recorder, **not** a persistent agent memory or completed universal TaskState system. It must not authorize commands, change Android permissions, modify confirmation gates or bypass OwnerGate. The installed/stable APKs are unaffected until a separately built APK is installed.

- Records bounded last 48 events in a synchronized in-memory deque.
- Captures coarse STT stage, Android recognition error code (including `ERROR_NO_MATCH=7`), wake-phrase presence, route (LOCAL or CLOUD), denial/busy/cancellation and returned outcomes.
- Assigns monotonically increasing per-process task IDs when a voice command or confirmation is started.
- Does **not** record voice transcripts, TTS/model replies, secrets, attachments, contacts, screenshot contents or exception messages.
- Adds `Voice task trace` to the existing passive Runtime Self-Test (last 10 events; codes only).
- `LocalActionEvidence` only marks `STATE_CONFIRMED` when the existing flashlight/volume readback returns its exact expected confirmation. Other successful `Result` objects are `RETURNED_UNVERIFIED`, not proof of world-state success.
- `MODEL_RETURNED` is deliberately `RETURNED_UNVERIFIED`: an LLM reply is not evidence that all its planned Android actions succeeded.
- The trace disappears on process death/restart; recent stage history is persisted only if the user explicitly saves/runs the existing diagnostic report. Neither trace nor self-test runs Android actions.

## Tests

On a machine with a Kotlin compiler/JDK:

```bash
bash scripts/test_voice_task_trace.sh
```

This runs pure JVM contract tests for bounded memory, private/enumerated records, IDs and readback semantics. The test **does not** prove Android voice behavior.

Then in the configured Android build environment:

```bash
bash scripts/build_runtime_self_test.sh
```

Run existing project validators, Gradle build and signing checks as usual. The branch is **not** device-verified until the new signed personal Lab APK is installed on the Samsung Galaxy A52 and the following cases are exercised.

## Device verification checklist

1. Run Self-Test before voice use: `Voice task trace` should be `NOT_CONFIGURED` (if this is a fresh process).
2. Say only `Джарвис` and then `выключи фонарик` within the command window. Expected trace includes `WAKE_ONLY`, `WAKE_WINDOW`, `ROUTE_LOCAL`, and `ACTION_RETURNED/STATE_CONFIRMED` when Android confirms it.
3. Say `Джарвис, выключи фонарик` in one phrase. Same route/confirmation, unless hardware fails to confirm.
4. Say `выключи фонарик` without a wake word and without an open command window. Expected `WAKE_MISSING` and no action.
5. If not recognized, `STT_ERROR(7)` indicates a SpeechRecognizer no-match failure rather than a model refusal.
6. If the app refuses because of missing login, authorization or active task, trace should show `AUTH_MISSING`, `OWNER_DENIED`, or `BUSY`.
7. Stop during a long command; previous cancellation-generation/gate invariants must remain effective. A `STALE_DISCARDED` event must not imply that an already-dispatched Android side effect was undone.
8. Compare self-test PSS, heap, microphone reliability and CPU responsiveness to baseline. No claim of performance improvement without device measurements.

## Explicitly deferred

- Persistent `TaskState` and transactional `EvidenceLedger` spanning UI + Voice.
- SQLite ExperienceStore, encryption-at-rest, TTL, retention/deletion UX.
- Capturing opt-in sanitized user transcription for finer debugging.
- Any self-learning or runtime modification of Android action/safety policies.

Treat the present release as **INSPECTED / JVM-TESTED only** until full Android build, signing and target-device tests pass.
