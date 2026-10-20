# Jarvis Lab — TTS diagnostics hotfix v9

Source branch: `fix/lab-speech-e3-3-tts-init-diagnostics-20261021`
Source commit / expected BUILD_REF: `f85a3e1474081a31258c7bf13377d2bd47cbf4ae`
Baseline: `ff45b894e8a7e24b3970e5acbe4a8d9cd4cfa7c7`.

Lab versionCode: **9**; Stable default remains 7, diagnosticsLab remains 12.
The only packaging change is the Lab version increment. Test fixes correct stale source assertions, add the real-decoder runner's existing VoiceStartupTrace dependency, and synchronize the capture fixture with actual close/lease release. No runtime Kotlin, OwnerGate, CELL, production voice, permissions, model lock or model versions changed relative to the requested baseline.

## Verification actually run

- Speech coordinator JVM: 26/26; speech adapter: 10/10; diagnostic session: 19/19.
- Android TTS playback host: 12/12; Lab adapter admission: 7/7; VoiceController ownership host: 8/8.
- Hearing release probes: normal/close/early 3/3; native-turn release fence: 9/9; hearing speech adapter: 4/4.
- Speech Engine Python unittest: 15/15.
- All 34 `scripts/validate_*.py`: PASS on final source HEAD.
- E3.3 and build_lab regression batch: 26/26 command invocations PASS (Lab authority rerun after updating its packaging expectation to v9).
- Capture host: 25 checks PASS. Real Silero + Russian Zipformer: silence rejection and 2/2 official labelled WAV phrase/routing checks PASS on Linux.
- Voice cancellation: 9 stop phrases, 5 normal phrases, 5 cancellation scenarios PASS. Speech-turn recovery: 16 assertions PASS. Refresh lifecycle: 23/23 PASS.
- Eight unsafe validator mutations were rejected after the fixes; independent review found no remaining issue in the reviewed changes.
- `git diff --check`: PASS.
- Android tasks: `:app:assembleLab :app:lintLab`, JDK17 / SDK37 / build-tools36. Final log and artifact identity are summarized in VERIFICATION.json.

Python/JVM/fake-platform checks and Linux native inference do not establish Samsung runtime behavior. PowerShell runners were not executed on this Linux host.

## Samsung Galaxy A52 — still unverified for this APK

Install as an update to the existing Lab, without uninstalling or clearing data. Re-enable **JarvisAccessibilityService** after updating, as required before subsequent action-dependent regression tests. This isolated speech diagnostic itself dispatches no Android actions.

1. Finish dictation/TTS and explicitly stop legacy voice mode. Open Settings → Диагностика → Speech Engine E3.3.
2. Allow the microphone if needed. Select «Включить эксперимент» → «Запустить один цикл», then say a short neutral phrase.
3. Record only the displayed **TTS-диагностика code**, whether speech was audible, and the final **IDLE/STOPPING** state. Do not publish the transcript or audio. Success for this diagnostic trial is either a concrete TTS failure code or real audible output; cloud tests do not decide the Samsung root cause.
4. Start a second explicit cycle to check failed-initialization recovery and reuse. Check button STOP during loading/listening/playback, background/rotation, mute, permission revocation, and return to legacy voice after OFF/CLOSED. No automatic restart or overlapping capture should occur.

Samsung TTS engine/voice availability, real audio focus, audible playback, repeated-cycle recovery, native callback timing, STOP/lifecycle behavior and memory/CPU/battery remain device gates.

## Publication

GitHub: VERIFIED — a fresh independent clone returned the actual APK with matching size and SHA-256. All 27 previous artifact branch refs and main remained unchanged.

Google Drive: BLOCKED — automatic approval review rejected exporting the private APK to a separate Drive destination without explicit user authorization. No Drive upload occurred. Overall storage policy status: PARTIAL, with the GitHub APK available and verified.
