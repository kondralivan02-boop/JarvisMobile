# Codex build checkpoint

Status: DEVICE_REGRESSION_REQUIRED_FOR_VOICE_CANCELLATION

Branch: `feature/runtime-self-test`

Latest build-verified head:
`0eb89aa8254d4870b4703d1e49924eef71d8e66e`

Last build-verified APK:
`0eb89aa8254d4870b4703d1e49924eef71d8e66e`

Last build-verified APK SHA-256:
`d75969b73c67345f9fcbaebed3c33e0ef4be7d0f4ae64960b35485b44d7e41b6`

## Latest real-device evidence

The d7421e8 APK is installed on the Samsung Galaxy A52.

Self-Test at 2026-10-07 22:31:20 confirmed:
- build identity exactly d7421e8e1bcdb8d084e6bc13cff4343ea33e9435;
- Notification Listener PASS;
- OpenAI saved session PASS;
- OwnerGate AUTHORIZED;
- Voice mode running=false;
- OpenAI telemetry commands=2 last_requests=2 max_requests=2 rate_limits_429=0;
- runtime load process_pss_mb=84 heap_used_mb=6 system_avail_mb=752 low_memory=false agent_busy=false;
- JarvisAccessibilityService NOT_CONFIGURED;
- ScreenCaptureService BLOCKED because current MediaProjection consent is absent, which is expected until the user grants it.

Do not run Accessibility-dependent regression conclusions until Accessibility is re-enabled.

## Changes after the verified d7421e8 build

- a534e89b4e96d0f890f83430b93f8bca42cdd43c: runtime message bubbles are selectable and long-press copies the visible message.
- c69d70d371a659a16cfdbf1071f836325b820c5b: explicit `Копировать ошибку` control copies the latest runtime error/failure/unverified diagnostic.
- a456b35f18708fc49a9d25baecc1abc351510ab0: UI validator enforces the one-tap error-copy contract.

These changes are COMMITTED + SOURCE-INSPECTED only. They are not yet Gradle/build/device verified.

## Required build pass

```bash
git switch feature/runtime-self-test
git pull --ff-only
git rev-parse HEAD
git diff --check
bash scripts/build_runtime_self_test.sh
```

Do not use GitHub Actions as a substitute. Do not skip a failing validator. If the first failure is a validator defect, fix that concrete defect and rerun the same entrypoint.

## Required report

```text
HEAD: <exact sha>
VALIDATORS: <actual results>
JVM REFRESH TESTS: <actual result>
GRADLE: BUILD SUCCESSFUL | FAILED
APK: <actual path or NONE>
APK SIZE: <bytes or NONE>
SHA256: <hash or NONE>
APKSIGNER: <actual result or NOT RUN>
FIRST FAILURE: <exact concise error if failed>
```

After BUILD SUCCESSFUL, install as an update and verify:
1. `Копировать ошибку` is visible in the horizontally scrollable top controls;
2. trigger or reuse a harmless diagnostic failure and confirm the button copies its exact line;
3. long-press a runtime message and confirm that exact visible message is copied;
4. re-enable Accessibility before continuing Home/Recents, Camera, notification-open, and other observed-screen regressions.

Safety invariants remain unchanged: OwnerGate, confirmation gates, password redaction, four-action cap, and truthful dispatch-vs-observed-success semantics must not be weakened.

## 2026-10-08 voice cancellation regression, next implementation pass

Device observation: Voice mode cannot hear spoken 'остановить' while processing, because VoiceForegroundService.executeCommand() calls stopListening() and onResults rejects recognition when processing=true. The chat microphone and background wake-phrase service are distinct pipelines. Typing 'остановить' while the agent is busy is rejected by AgentExecutionGate, not interpreted as cancellation. Calendar launch can occur after this rejected text; duplicate calendar open requests and redundant Recents have been observed. Do not call a user reaction-time race a valid cancellation test.

Required next engineering work:
1. Implement a shared cancellation intent/controller for chat UI, voice mode and notification; cancel generation before further Android actions, suppress stale TTS and UI/history publication, and distinguish stopping listening from cancelling an action.
2. Provide an actual speech-interruption mechanism that can receive 'стоп, Джарвис' during processing; do not pretend that adding a keyword to the currently stopped SpeechRecognizer works. Evaluate recognizer ownership and audio focus before implementation; keep microphone/FGS lifecycle bounded.
3. Add deterministic fake-executor tests with barriers for cancel-before-dispatch, cancel-between-actions, cancel-during-network, and post-dispatch limits. Test no late actions/replies, preserve Android action budget and OwnerGate.
4. Investigate duplicate Recents and calendar actions; retain truthful dispatched-versus-observed semantics.
5. Run scripts/build_runtime_self_test.sh and report exact build/APK evidence. Existing current HEAD is NOT Gradle verified.

Device preflight: remind user to enable JarvisAccessibilityService after APK update. The 2026-10-08 03:44:31 Self-Test on d7421e8 had Accessibility PASS, Voice running=true, voice success=28 errors=27, PSS=90MB, heap=5MB, agent_busy=false; this does not establish successful cancellation.

## 2026-10-08 implementation and verification checkpoint

Latest code changes since the installed d7421e8 APK:
- 9066884: separate CANCEL_COMMAND notification action from full voice STOP (unbuilt).
- 39807c1: recognizer rearmed while voice agent processes; exact stop utterances accepted (unbuilt).
- 6d19be8: process-wide atomic cancellation epoch, shared stop phrase parser, stale TTS checks, interruptible confirmed voice path (unbuilt).
- 932e1cf: typed/chat-mic stop bypasses auth and busy gate; UI worker epochs and UI-thread publication guards (unbuilt).
- 70902be: static voice cancellation integration contract, Kotlin/JVM fake-executor regression tests and build script integration (unbuilt).

Evidence available in this conversation: 10/10 GitHub-source static invariants checked; separate Kotlin/JVM standalone helpers and 2 deterministic fake-executor cancellation scenarios PASS in local tool environment. Android Gradle/app compilation and device testing NOT RUN. The local container has no Android SDK/Gradle installation and cannot resolve dl.google.com to install the SDK. No current owner-binding hashes in build environment. DO NOT represent those results as full APK pass.

Known limitations: the voice service uses the existing single SpeechRecognizer in a receive-stop-while-processing loop, NOT a separately proven hotword/audio subsystem; Android recognizer/TTS conflicts and microphone ownership require device testing. Cancellation is cooperative, cannot undo an already-dispatched Android action, and an in-flight HTTP call may retain the execution gate until it returns. History append versus cancellation has a small concurrency window. VoiceService + VoiceController simultaneous microphone use needs investigation. Duplicate Recents/calendar actions remain untriaged.

Next: In the existing Codex Android environment run the authoritative build entrypoint with owner hashes supplied securely, not committed. After successful APK install on Samsung Galaxy A52 remind user to enable JarvisAccessibilityService. Test with a slow two-step command and 'Стоп, Джарвис', capturing action logs and runtime identity; do not rely on human reaction race or claim device PASS without observed evidence.

## 2026-10-08 runnable Kotlin sanity pass

The voice parser lacked a terminating closing brace after commit 70902be5. Fixed at 2fb1ddb; regression test added at 3522cf1.
Five cancellation JVM scenarios now compile and pass, including worker failure capture. In the conversation's Linux container, 50 JVM repetitions passed; Kotlin source SHA hashes matched the GitHub blobs. This does not verify Android integration. Current environment only has JDK 21 and lacks Android SDK 37, so Gradle/app signing was NOT run. No fresh APK produced. Obtain JDK 17 and SDK 37 in the authorized Android build environment, with local owner SHA-256 values; never commit those values.

## 2026-10-08 voice self-listening / duplicate start fix

Code head `aacd0a50a09c715d15b8c4133da3aa621b8a77ca` adds two unbuilt runtime fixes:
- SpeechRecognizer does not restart while `activeUtteranceId != null`, preventing Jarvis TTS from being fed back as user speech. Recognition during agent processing remains allowed so explicit stop phrases can still interrupt before TTS reply begins.
- MainActivity refuses duplicate Voice mode start requests when `VoiceForegroundService.serviceRunning` is already true, avoiding repeated foreground-service starts and repeated conversation clutter.
- `validate_voice_lifecycle.py` now enforces both contracts.

Source inspection on the GitHub HEAD: 7/7 targeted invariants PASS. Android/Gradle/device verification is still required.


## 2026-10-08 Codex build verification for 0eb89aa

Codex build report for exact HEAD `0eb89aa8254d4870b4703d1e49924eef71d8e66e`:
- `git diff --check`: PASS.
- validators: 17/17 PASS plus voice-cancellation static PASS.
- refresh JVM: 23/23 PASS.
- voice JVM: 5 deterministic cancellation scenarios PASS; 9 stop phrases and 5 ordinary phrases PASS.
- Gradle: BUILD SUCCESSFUL in 19 seconds.
- APK: `JarvisMobile-0eb89aa.apk`, 1,234,303 bytes.
- SHA-256: `d75969b73c67345f9fcbaebed3c33e0ef4be7d0f4ae64960b35485b44d7e41b6`.
- apksigner: verifies, v2 PASS, one signer.
- first failure: none.
- Codex workspace path: `/workspace/artifacts/JarvisMobile-0eb89aa.apk`.

This establishes Android build/signature evidence, NOT Samsung runtime behavior. The last device-verified runtime APK remains d7421e8 until 0eb89aa is installed and exercised.

Required device regression after install:
1. Re-enable `JarvisAccessibilityService` and confirm Self-Test shows Accessibility PASS.
2. Confirm build identity is exact `0eb89aa8254d4870b4703d1e49924eef71d8e66e`.
3. Start Voice mode once, then press its start control again. PASS: no duplicate foreground-service start / no duplicate "VOICE MODE включён" conversation clutter.
4. Issue a command that keeps the agent busy long enough to interrupt, then say `Стоп, Джарвис`. PASS: no later Android action or stale AI/TTS reply is emitted after cancellation; an already-dispatched action may remain irreversible.
5. Let Jarvis speak a normal reply. PASS: its own TTS is not recognized as a new user command.
6. Capture Self-Test and action/chat log on any failure.

## 2026-10-08 bounded one-shot dictation and shutter safety

The branch now contains additional **UNBUILT** changes after UI source review:
- `VoiceController.kt` stops one-shot `ERROR_NO_MATCH(7)` retrying after 3 backoff retries (4th NO_MATCH ends the attempt); the persistent foreground voice-mode retry loop is unchanged.
- `ActionSafetyPolicy.kt` always requests a **separate** camera-shutter confirmation even if a user's original request explicitly asks for a photo. New labels include `сним`, `съём`, `съем`, `спуск`.
- `scripts/tests/CameraSafetyPolicyJvmTest.kt` added; `scripts/validate_camera_flow.py` executes 24 Kotlin/JVM test cases if `kotlinc` is available.
- Exact source files, with Git blob hashes matching the branch, compiled and passed 24/24 local Kotlin/JVM policy tests on Kotlin 1.9.0 / JDK 21. GitHub source assertions for recent voice/UI changes passed 21/21.
- Full Python validators and Android Gradle **NOT RUN** on this new branch tip; no new signed APK produced.

Required Codex pass: `git switch feature/runtime-self-test && git pull --ff-only`, `git diff --check`, then `bash scripts/build_runtime_self_test.sh` in existing Android SDK 37/JDK 17 environment with owner-binding hashes supplied securely. Confirm exact HEAD and compiler/apksigner results. Never substitute the old `0eb89aa` APK or a GitHub source PASS.

Device safety regression: re-enable JarvisAccessibilityService after update, run Self-Test, verify `ERROR_NO_MATCH(7)` attempts are finite for the one-shot mic, and explicitly check that `Сделай снимок` **cannot** activate the camera shutter before the separate `подтверждаю` response. Recognized camera labels are now gated; unrecognized labels and changes of screen between prompt/confirmation remain device-test risks.
