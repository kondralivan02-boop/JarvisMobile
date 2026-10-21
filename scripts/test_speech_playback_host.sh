#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
kotlinc tests/fixtures/speech-playback/*.kt \
  lab-research/speech-engine/kotlin/src/*.kt \
  app/src/main/java/io/jarvis/mobile/voice/LabAudioOwnership.kt \
  app/src/main/java/io/jarvis/mobile/voice/VoiceController.kt \
  app/src/main/java/io/jarvis/mobile/hearing/{HearingEngine,PcmRing,PcmCapture,EnergySegments,NeuralSpeechSegments,HearingBackendWarmup}.kt \
  app/src/lab/java/io/jarvis/mobile/lab/speech/{OfflineRussianVoice,AndroidSpeechPlayback,HearingSpeechAsr,LabSpeechCycleAdapter}.kt \
  tests/kotlin/{AndroidSpeechPlaybackHostTest,LabSpeechAdapterHostTest,VoiceControllerSpeechOwnershipHostTest}.kt -nowarn -include-runtime -d "$out/playback.jar"
java -cp "$out/playback.jar" io.jarvis.mobile.lab.speech.AndroidSpeechPlaybackHostTestKt
java -cp "$out/playback.jar" io.jarvis.mobile.lab.speech.LabSpeechAdapterHostTestKt
java -cp "$out/playback.jar" io.jarvis.mobile.voice.VoiceControllerSpeechOwnershipHostTestKt
