#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v kotlinc >/dev/null || { echo 'BLOCKED: missing kotlinc' >&2; exit 2; }
command -v java >/dev/null || { echo 'BLOCKED: missing java' >&2; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc \
  "$repo_root/app/src/main/java/io/jarvis/mobile/voice/VoiceServiceLifecycleCounters.kt" \
  "$repo_root/tests/kotlin/VoiceServiceLifecycleCountersTest.kt" \
  -include-runtime -d "$tmp/voice-service-lifecycle-counters.jar"
java -jar "$tmp/voice-service-lifecycle-counters.jar"
kotlinc \
  "$repo_root/app/src/main/java/io/jarvis/mobile/voice/VoiceServiceLifecycleCounters.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/voice/VoiceServiceLifecycleTrace.kt" \
  "$repo_root/tests/fixtures/voice_service_lifecycle/android/content/Stubs.kt" \
  "$repo_root/tests/fixtures/voice_service_lifecycle/build/BuildConfig.kt" \
  "$repo_root/tests/kotlin/VoiceServiceLifecycleTraceHostTest.kt" \
  -include-runtime -d "$tmp/voice-service-lifecycle-trace.jar"
java -jar "$tmp/voice-service-lifecycle-trace.jar"
