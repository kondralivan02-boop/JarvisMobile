#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v kotlinc >/dev/null || { echo "kotlinc is required" >&2; exit 2; }
command -v java >/dev/null || { echo "java is required" >&2; exit 2; }

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

kotlinc \
  "$repo_root/experiments/vision-bridge/src/main/kotlin/io/jarvis/mobile/visionbridge/VisionBridgeFrameGate.kt" \
  "$repo_root/experiments/vision-bridge/tests/VisionBridgeFrameGateTest.kt" \
  -include-runtime -d "$tmp/vision-bridge-tests.jar"
java -jar "$tmp/vision-bridge-tests.jar"
