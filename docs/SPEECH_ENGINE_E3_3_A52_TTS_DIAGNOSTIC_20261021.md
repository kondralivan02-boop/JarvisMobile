# E3.3 A52 TTS failure: diagnostic instrumentation and failed-init retry

2026-10-21. Base: `6f096b1d61547a92b5a2e09cd0c156c7d152f195`.
Observed on Samsung Galaxy A52, Android 14:
- Speech recognition succeeded; UI showed recognized Russian text.
- System Android TTS sample audibly worked.
- E3.3 diagnostic screen showed a generic TTS failure and returned to IDLE,
  without audible output.

## Code-verified gaps
`AndroidSpeechPlayback` requires an offline-marked Russian Voice from Android.
System TTS playback alone does not prove that this strict requirement is satisfied.
It also rejects initialization failures without releasing its unsubmitted
TextToSpeech engine, so a later explicit cycle cannot retry TTS initialization.
The activity only showed generic `Failure.TTS`. An IDLE failure message
incorrectly suggested release-witness was still pending.

## Narrow Lab-only change
- Show bounded constant-only TTS issue codes on the diagnostic Activity (no voice name,
  text, transcripts, audio, network metadata, credentials, or persistent logs).
- Distinguish native init failure/timeout, offline Russian voice missing,
  language/voice selection, denied AudioFocus, speak rejection and playback error.
- Shut down an engine only after the attempt was **never submitted** and init
  failed/timed out. Protect retry from late onInit callbacks using a generation.
- Preserve strict local voice policy, native utterance release witnesses, STOP,
  lifecycle, exclusive audio ownership and disabled production routing.
- Clarify that IDLE after a failure means coordinator release completed; only
  STOPPING indicates actual wait for release.

## Required verification
```bash
bash scripts/test_speech_playback_host.sh
bash lab-research/speech-engine/kotlin/run-tests.sh
python3 scripts/validate_speech_diagnostic_entry.py
git diff --check
# In prepared JDK17/Android SDK37 environment:
JARVIS_BUILD_REF="$(git rev-parse HEAD)" ./gradlew :app:assembleLab :app:lintLab --console=plain --no-daemon -Pkotlin.compiler.execution.strategy=in-process
```

Host fakes cannot determine the actual Samsung TTS root cause. On the A52,
install only a built and signature-verified Lab APK and repeat one explicit
diagnostic cycle. Record the new TTS-диагностика code (no command text), audible
output and final IDLE/STOPPING state. Don't claim device PASS before that.
