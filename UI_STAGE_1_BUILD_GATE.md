# JarvisMobile — UI stage 1 build gate

Branch: feature/runtime-self-test
Latest unbuilt source checkpoint: 1b92e1c809741a39f48d36097af0629aa4b9f23f
Last Android build-verified code: 0eb89aa8254d4870b4703d1e49924eef71d8e66e

## Implemented, source only

- Chat-first main screen with collapsed Settings, diagnostics and manual model selection.
- Empty conversation greeting, without startup model telemetry clutter.
- Voice mode start and stop from the main UI.
- Prevent chat microphone start while foreground voice mode is running or starting.
- Cancel one-shot recognition before foreground recognition starts.
- Preserve OwnerGate, confirmations, conversation cap, self-test and error copying.

## Evidence and remaining gate

22 of 22 targeted GitHub source assertions passed.
The current UI commit has NOT been compiled with Android Gradle and has NOT been device tested.
Do not republish old APK 0eb89aa as a new UI build.
GitHub Actions are not an available build route. Build in the existing Codex Android environment.

## Required build

Read AGENTS.md, DEVELOPMENT_RULES.md, PROJECT_STATE.json and CODEX_HANDOFF.md.
Confirm exact HEAD and use a fast-forward checkout.
Run git diff --check and bash scripts/build_runtime_self_test.sh.
Preserve owner-binding and signing material outside the repository.
Report actual compiler and validator results plus APK hash and apksigner verification.

## Samsung checks after a successful APK

Re-enable JarvisAccessibilityService after update.
Self-Test must show the new exact build ID and Accessibility PASS.
Check the welcome greeting, New chat, Settings toggle, model choice, error copy and microphone controls.
Verify the voice mode can start and stop and a one-shot microphone tap does not compete with it.
Recheck one spoken Android command, stop cancellation and ERROR_NO_MATCH telemetry.
Do not label source checks as Samsung runtime success.

## Priority

Finish and test UI before changing the system TTS voice.
Continue diagnosing runtime/voice errors in parallel.

## Follow-up UI commit checkpoint, 2026-10-08

- `44905248`: all screen spacing now uses density-aware dp where changed, buttons styled consistently, ChatGPT-like flatter reply layout.
- `ad6aaa97`: idle attachment badge hidden, populated attachment badge shown when reading a file, microphone/attachment/send affordances have accessibility labels.
- Source changes in these commits are UNBUILT; latest built APK is still `0eb89aa`.
- The planned Codex build is a dedicated checkpoint after the UI stage, not required after each visual tweak.
- Verify the updated UI via actual Gradle build, tests and device before declaring pass. Preserve OwnerGate, confirmation and 4-action budget.

## 2026-10-08 read-only review and focused fixes

Latest UI code checkpoint after review: `e6d735c6a32294795f1501944dfc94076bbebb7e` (UNBUILT, no new APK).
Reviewed `MainActivity.kt`, `VoiceController.kt`, `VoiceForegroundService.kt`, UI and voice lifecycle validators, security calls and runtime gates.
- 41/41 selected source contracts passed on pre-review code.
- Found and fixed routine OpenAI sign-in messages polluting an empty conversation.
- Found and fixed synchronous Android start/stop service exception handling and visible error state.
- Found and narrowed a voice-mode stop transition gap: while the foreground service is stopping, one-shot mic is gated, with bounded UI state recheck.
- 16/16 selected post-change source checks passed.
- Source presence checks do NOT prove Android behavior. GitHub cannot run the real device. No Gradle or full repository Python validator suite was run in this review.

**Mandatory next steps in Codex Android build environment:** read repository rules, run `git diff --check`, `bash scripts/build_runtime_self_test.sh`, verify apksigner and owner-bound APK SHA-256; do not use GitHub Actions; do not mark the new UI device-tested without installing the new signed APK. After update, enable JarvisAccessibilityService and check Self-Test PASS.

**New Samsung regression cases:**
1. New conversation starts with `Чем могу помочь?`, signing in does not create service/identity bubbles; model selection remains accessible in Settings.
2. Voice start then stop, quick repeated taps during shutdown, then one-shot mic: never start competing recognizers; the main button reflects the real foreground service.
3. Rejected microphone permission or failed voice service start leaves UI usable, not stuck at `Остановить голос`.
4. Voice recognition `ERROR_NO_MATCH(7)` backoff, explicit cancellation, and OwnerGate unchanged.

## 2026-10-08 additional regression and safety pass

- One-shot microphone `ERROR_NO_MATCH(7)` retry loop was previously unbounded. `VoiceController.kt` now permits up to 3 retries, with the fourth NO_MATCH ending the attempt and displaying a status message. Persistent voice-mode recognition is unchanged. The lifecycle source validator enforces this constraint.
- Previously `ActionSafetyPolicy` allowed recognized camera shutter activation without a separate confirmation when the original user message explicitly requested a photo. Now it always returns `Подтвердить съёмку фотографии` for recognized shutter labels regardless of the request-intent flag.
- Camera target labels extended with `сним`, `съём`, `съем`, and `спуск`.
- Independent Kotlin/JVM test of exact Git blob-matched `Action.kt`, `ActionSafetyPolicy.kt`, `CameraSafetyPolicyJvmTest.kt`: 24/24 PASS on JDK 21 / Kotlin 1.9.0. Added the test to `scripts/validate_camera_flow.py` when `kotlinc` exists.
- GitHub-based targeted source checks for voice/UI: 21/21 PASS. This was **not** the full Python validator run.
- **Unverified:** Android Gradle compile and owner-bound APK signature on current branch, runtime Android recognition backoff, camera UI target labelling, and shutter confirmation on the Samsung device.

Next Codex build must check exact latest HEAD, run `bash scripts/build_runtime_self_test.sh`, and report the first real compiler/validator failure rather than treating source tests as APK success. On Samsung, verify a photo requested by voice/text **does not fire the camera shutter before a separate confirmation**. Preserve OwnerGate, action cap, notification/screen-safety policies and cancellation gates.
