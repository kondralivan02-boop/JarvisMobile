#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../../.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc "$root/lab-research/ai-provider-port/src/ProviderRoutingPolicy.kt" \
  "$root/lab-research/ai-provider-port/tests/ProviderRoutingPolicyTest.kt" \
  -include-runtime -d "$tmp/provider-routing.jar"
java -jar "$tmp/provider-routing.jar"
