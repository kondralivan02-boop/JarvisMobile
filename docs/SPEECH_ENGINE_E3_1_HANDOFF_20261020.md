# Jarvis Speech Engine E3.1: release gate and performance/model handoff

Date: 2026-10-20.
Source branch: `experiment/lab-speech-e3-release-witness-20261020`.
Base: `experiment/lab-unified-speech-eval-20261020` @ `665d22241429a53d0bfa1c36dfcafd45a6779eec`.

## Actual change

Added an opt-in `HearingEngine.whenCurrentTurnWorkerReleased()` witness.
A cancelled Result during native model acquisition is not a release witness.
Callbacks wait until the engine's single worker has completed the turn's native
load/use/reset and PCM capture cleanup. The witness uses monotonically
increasing turn sequence numbers, so a reentrant next start cannot be
accidentally acknowledged by the previous turn. The code does not enable or
connect unified speech inside either Android app variant.

This does NOT prove native backend object disposal, Android TTS playback
release, on-device quality, or process-death resilience. The original
HearingEngine backend is cached across normal turns.

## Model choice, provisional speed targets

- Runtime: retain the installed sherpa-onnx 1.12.14. No second ONNX runtime.
- ASR control: existing RU streaming Zipformer INT8. Compare streaming T-one RU
  against identical recorded PCM. Do not substitute a challenger until the
  exact weights, licence, runtime compatibility and device accuracy are verified.
- TTS control and safe fallback: Android system TTS. Piper Ruslan medium is a
  noncommercial preview only (CC BY-NC-SA 4.0 dataset). Piper Irina has
  unverified dataset rights. Neither is approved for redistributable/commercial
  APK integration. A voice model with verified weights rights is still needed.
- Proposed **acceptance targets**, not observed timings: A52 offline short
  response (end of utterance to first audio) p90 <= 2.0 s; TTS real-time
  factor p90 < 1.0; ASR challenger WER at least 15% relatively below Zipformer
  on a frozen sample set, without increased false wakes or unsafe command
  routing. Record cold-start latency, PSS, temperature/battery before gating.
  If targets fail, keep proven baseline instead of lowering Android safety.

## Reproduce checks (no GitHub Actions)

From repo root in a prepared Kotlin/JDK host:

```bash
bash lab-research/speech-engine/kotlin/run-hearing-probe.sh
python3 -m unittest discover -s lab-research/speech-engine/tests -v
```

The probe compiles the **existing** HearingEngine plus its fake PCM/backend
adapters. It runs native-turn ordering scenarios `normal`, `close`, `early`
and the dedicated nine-case turn-release fence test. No APK is produced.

Next, in a local/Codex environment with Android SDK and the pinned Gradle
configuration, run the relevant Lab validators and `assembleLab`. Build
successful is not device successful. Do not run Actions, alter main or add
credentials. Preserve exact Lab-only OFF-by-default behavior.

## Remaining E3.2 gate

1. An utterance-ID-specific TTS playback/stopping release acknowledgement.
2. A Lab-only adapter that joins `SpeechAsr`, `SpeechResponder`, `SpeechTts`
   to the same coordinator and does not treat STT transcript as authority.
3. Tests for STOP across worker release, old callbacks, new cycle, process
   recreation, resource overlap and fallback.
4. Real Samsung A52 measurements and listening review, with an explicit offline
   test disabling system STT fallback.

No approved voice weights and no new device-tested unified APK yet.
