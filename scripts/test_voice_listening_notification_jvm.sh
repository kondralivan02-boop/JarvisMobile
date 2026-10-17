#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v kotlinc >/dev/null || { echo "BLOCKED: kotlinc unavailable" >&2; exit 2; }
command -v java >/dev/null || { echo "BLOCKED: java unavailable" >&2; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc \
  "$repo_root/app/src/main/java/io/jarvis/mobile/voice/VoiceListeningNotification.kt" \
  "$repo_root/tests/kotlin/VoiceListeningNotificationTest.kt" \
  -include-runtime -d "$tmp/voice-listening-status.jar"
java -jar "$tmp/voice-listening-status.jar"
