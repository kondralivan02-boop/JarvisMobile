# Grok read-only review triage, 2026-10-17

**Scope:** isolated Lab changes; base branch `fix/lab-cognitive-core-cg02-safety-20261017` at `5d4d4dfafa0c602d3eb01ff3a8a232588ba10307`. Grok read the older `feature/lab-cognitive-core-cg02-20261017` branch at `65d2b21160a8b0e2c429c8b80ed10d1914ad7cb0`. No changes are made to installed Lab, stable Mobile, CELL contract, or the Android action executor.

## Finding 1: Silero PCM frame size, confirmed boundary weakness (fixed)

`HearingEngine.start()` already accumulates short `PcmSource.read()` results into a `ShortArray(512)` and calls `decoder.accept(frame)` only at `filled == 512`. Also, `NeuralSpeechSegments.accept()` requires 512 samples. Thus **no evidence** that ordinary audio capture reaches the VAD with an invalid frame.

Nevertheless, the previous direct Lab backend's `accept()` invoked the neural VAD and mutated rolling context *before* reaching the segmentation guard; it could throw on frames longer than 512 or compute on zero-padded short frames. New pure-Kotlin `SileroVadWindow.prepare()` rejects malformed frames before VAD inference and context changes. `advance()` preserves the last 64 real PCM samples. The Lab backend now delegates to these functions, leaving all native model settings unchanged. Host test checks 512-sample correctness, cross-frame context, short/long frames and untouched context on rejection.

## Finding 2: persistence comment, ambiguous wording (clarified)

`LabCellMemory` stores confirmed encrypted records in `noBackupFilesDir` as designed. Only CELL's **enabled/OFF flag** is process-local and reset to OFF after process restart/update. The old one-line KDoc was about this flag, not a claim that the memory ciphertext is volatile. Expanded the comment. No storage semantics or encryption changes.

## Finding 3: erase fail-closed, intentional behavior (preserved)

Android `AtomicFile.delete()` deletes the base file plus its `.new` and legacy `.bak` counterparts on the target Android 14 implementation. After deletion, the existing `check()` ensures these bytes do not remain. If removal fails, reporting a successful wipe would be unsafe. Keep the check and add a stable diagnostic label `CELL_ERASE_INCOMPLETE`. `CellStore.wipe()` begins the deleting state and only returns to OFF on successful completion; failure does **not** falsely report success.

A failed `check()` can surface an exception to an uncaught caller; actual Android runtime and storage failure paths have **not** been tested in this change. Do not treat a host JVM success as evidence that secure erase survives a physical filesystem failure or device process crash.

## Verification and remaining work

`bash scripts/test_silero_vad_window_jvm.sh` validates the exact new Lab frame helper through 19 JVM assertions. The test is on the same source file added to the branch. It does **not** initialize real Silero/sherpa-onnx native models and cannot prove Android build or device behavior.

`HearingEngine` remains the actual 512-sample producer. The edited `LabHearingBackend` was reviewed for calling the new helper, but **Android SDK and native sherpa-onnx are not available** in this session, so Android Gradle build, actual Lab backend native VAD, and Galaxy A52 testing are **NOT RUN**.

Review follow-up: rerun preexisting hearing/CELL JVM tests in the full repository, `assembleLab` and `lintLab` in the configured Android environment, then on A52 re-enable `JarvisAccessibilityService` as applicable, confirm local wake/STOP and an ordinary valid audio session. For CELL, test OFF after process restart, persisted ciphertext after enable, successful wipe, and a simulated/instrumented delete failure; do not delete real owner data for a test.

Grok's remark that it saw no obvious errors in the cognitive files was limited to its older snapshot; it was not a test. The newer CG-02 safety work was on a different branch.
