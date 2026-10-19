# Cognitive Attention Contract (experimental, disabled by default)

Status: PURE KOTLIN LAB CONTRACT (isolated, OFF). No production caller, Android runtime integration, APK build, or device verification.
Base: fix/lab-voice-rearm-after-speech-20261017 @ cb2dc45a21764f2c51b6cf6f42229ba51e3b4b43

## Goal
Cognitive Core should influence *behavior*, not only sequence Android actions. Use selective attention and action inhibition as functional engineering analogies inspired by neuroscience; do not claim a biological brain simulation.

## Boundaries
- Hearing Engine detects acoustic events and produces bounded, attributed observations; it does not authorize actions.
- Attention Controller classifies events as IGNORE, OBSERVE, or DELIBERATE using addressability, current dialogue state, evidence, confidence, resource budget and user intent.
- Cognitive Core reasons over a bounded, timestamped snapshot and proposes behavior: WAIT, LISTEN, RESPOND, ASK_CLARIFICATION, EXECUTE, or CANCEL.
- Voice Runtime alone owns SpeechRecognizer/TTS/PCM lifecycles and applies valid listening transitions.
- Action Engine performs allowed actions only after existing OwnerGate, Android permission and confirmation checks.
- CELL stores only validated context according to memory governance. History is not current state or permission.

## Required invariants
1. Explicit STOP and microphone-off override any model output; STOP must remain available through an independent reliable path appropriate to runtime state.
2. Cognitive decisions cannot grant permissions, bypass OwnerGate, or trigger unrestricted background recording.
3. Late ASR, TTS, network and planning callbacks are discarded by turn/session generation.
4. No simultaneous competing PCM capture, SpeechRecognizer and TTS self-listening.
5. A command is not complete until execution evidence confirms the expected observable result; uncertainty must be reported.
6. The controller must have deterministic low-cost fallbacks when models are unavailable, timed out or uncertain.
7. No continuous cloud streaming of ambient audio; bounded local buffers, explicit lifecycle and no secret persistence.
8. Resource budgets and cancellation apply to every decision; avoid waking heavy models for every noise event.
9. The experiment is isolated, opt-in and disabled by default; no production wiring in this change.

## Event contract (minimal metadata gate implemented; end-to-end integration not implemented)
Input: event_id, session_generation, monotonic_timestamp, source, source_confidence, bounded_payload, current_turn_state, active_task_state, microphone_policy.
Output: decision_id, source_event_id, session_generation, attention_class, proposed_behavior, confidence, rationale_code, expiry_ms.
Policy checks and runtime transitions occur AFTER this output, never inside the model.

## Turn-taking hypothesis
Wake event -> addressability assessment -> command intake -> semantic completeness assessment -> behavior proposal -> independent safety gate -> execute/answer -> verify -> return to appropriate idle state.
Silence duration is supporting evidence, not sole proof of completed intent. When uncertain, prefer waiting or asking clarification over executing a guessed command.

## Test plan before integration
- Addressed speech vs bystander speech and noise (labeled Russian speech trials).
- Interrupted and unfinished utterances; meaningful pauses; overlapping speakers.
- TTS echo, user barge-in, late callback after cancellation, and repeated wake.
- STOP during capture, processing, TTS and network waits.
- Process death/recovery, permission revocation, OwnerGate denial and microphone-off.
- CPU/battery/memory/latency baseline on Samsung Galaxy A52 Android 14.
- No false action, no unauthorized action, no double microphone ownership.

## Integration gate
Implement as separate lab-only module with an explicit feature flag OFF by default. Add deterministic JVM tests and static contracts, run full Android Gradle build, then labeled device trials. No change to production VoiceForegroundService until these gates pass.

## Implementation checkpoint: 2026-10-19 (Stage C, isolated)

`app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveAttentionGate.kt`
contains only a stateless, deterministic metadata gate. It accepts bounded event
identity, generation, monotonic timestamp, caller-supplied source/confidence,
addressability and meaning hints; returns IGNORE/OBSERVE/DELIBERATE and an
advisory behavior with reason and expiry.

Key limitations: caller-supplied origin is **not attestation**; no semantic
understanding, real audio or microphone control, background listener, action
dispatch, task cancellation, CELL read, cloud request or Android state verification.
Even its CANCEL proposal is not an executed STOP. `hasActiveTurn` is reserved
for future verified conversation integration; it grants no privileges.

Hard negative gates cover late generation/time, oversized metadata, ambient
speech, TTS echo, microphone OFF/speaking, low confidence and depleted
reasoning budget. Model and memory events cannot masquerade as user commands
or device facts. A user-control STOP is advisory even with microphone OFF.
No global shared event queue or second runtime was created.

**Host verification:** `bash scripts/test_cognitive_attention_gate_jvm.sh`
compiled the actual pure Kotlin source with `kotlinc` and ran 32 JVM checks:
**32 PASS / 0 FAIL**. No Android SDK, Gradle assemble/lint, connected
Samsung, or real-voice tests ran as part of this checkpoint.
Before any production voice wiring, require explicit integration scope,
authenticated source attribution, cancellation/turn lifecycle review, isolated
system tests, Android build, and A52 device measurements.
