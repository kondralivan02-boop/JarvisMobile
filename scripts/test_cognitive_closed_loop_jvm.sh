#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if ! command -v kotlinc >/dev/null 2>&1; then
  echo "Kotlin compiler not found" >&2
  exit 2
fi
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
kotlinc \
  app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveClosedLoop.kt \
  tests/kotlin/CognitiveClosedLoopTest.kt \
  -include-runtime -d "$out/cognitive-closed-loop.jar"
java -jar "$out/cognitive-closed-loop.jar"
