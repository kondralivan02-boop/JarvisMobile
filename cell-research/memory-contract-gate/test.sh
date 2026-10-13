#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc "$root/src/MemoryContract.kt" "$root/tests/MockJarvis.kt" \
    "$root/tests/MemoryContractGateTest.kt" -include-runtime -d "$tmp/gate.jar"
java -cp "$tmp/gate.jar" io.jarvis.mobile.cellresearch.contract.MemoryContractGateTest
