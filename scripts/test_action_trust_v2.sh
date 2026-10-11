#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
command -v kotlinc >/dev/null || { echo 'SKIP: kotlinc unavailable'; exit 2; }
command -v java >/dev/null || { echo 'SKIP: java unavailable'; exit 2; }
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc \
  "$root/app/src/main/java/io/jarvis/mobile/agent/Action.kt" \
  "$root/app/src/main/java/io/jarvis/mobile/agent/ActionSafetyPolicy.kt" \
  "$root/app/src/main/java/io/jarvis/mobile/agent/ActionTrustPolicyV2.kt" \
  "$root/tests/kotlin/ActionTrustPolicyV2Test.kt" \
  -include-runtime -d "$tmp/action-trust-v2.jar"
java -jar "$tmp/action-trust-v2.jar"
