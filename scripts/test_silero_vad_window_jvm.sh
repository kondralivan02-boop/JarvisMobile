#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v kotlinc >/dev/null || { echo 'BLOCKED: missing kotlinc' >&2; exit 2; }
command -v java >/dev/null || { echo 'BLOCKED: missing java' >&2; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc \
  "$root/app/src/lab/java/io/jarvis/mobile/hearing/SileroVadWindow.kt" \
  "$root/tests/kotlin/SileroVadWindowTest.kt" \
  -include-runtime -d "$tmp/vad-window.jar"
java -jar "$tmp/vad-window.jar"
