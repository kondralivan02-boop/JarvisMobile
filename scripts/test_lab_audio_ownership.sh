#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
kotlinc app/src/main/java/io/jarvis/mobile/voice/LabAudioOwnership.kt \
  tests/kotlin/LabAudioOwnershipTest.kt -include-runtime -d "$out/ownership.jar"
java -jar "$out/ownership.jar"
