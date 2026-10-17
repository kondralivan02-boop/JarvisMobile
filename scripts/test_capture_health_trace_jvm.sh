#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v kotlinc >/dev/null || { echo 'BLOCKED: kotlinc missing' >&2; exit 2; }
command -v java >/dev/null || { echo 'BLOCKED: java missing' >&2; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc \
  "$root/app/src/main/java/io/jarvis/mobile/hearing/CaptureHealthTrace.kt" \
  "$root/tests/kotlin/CaptureHealthTraceTest.kt" \
  -include-runtime -d "$tmp/capture-health.jar"
java -jar "$tmp/capture-health.jar"
