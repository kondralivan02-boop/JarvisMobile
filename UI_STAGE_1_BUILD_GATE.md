# JarvisMobile — UI stage 1 build gate

Branch: feature/runtime-self-test
Latest unbuilt source checkpoint: ad6aaa97de0664bfe2f481fa7201b6242fd4aff5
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
