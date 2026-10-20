#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../../.." && pwd)"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
cd "$root"
kotlinc lab-research/speech-engine/kotlin/src/*.kt \
  app/src/main/java/io/jarvis/mobile/voice/LabAudioOwnership.kt \
  lab-research/speech-engine/kotlin/tests/{SpeechCoordinatorJvmTest,SpeechAdapterJvmTest}.kt \
  lab-research/speech-engine/kotlin/tests/SpeechDiagnosticSessionTest.kt \
  -jvm-target 17 -include-runtime -d "$out/speech-tests.jar"
java -cp "$out/speech-tests.jar" io.jarvis.mobile.lab.speech.SpeechCoordinatorJvmTestKt
java -cp "$out/speech-tests.jar" io.jarvis.mobile.lab.speech.SpeechAdapterJvmTestKt
java -cp "$out/speech-tests.jar" io.jarvis.mobile.lab.speech.SpeechDiagnosticSessionTestKt
