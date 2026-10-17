#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
kotlinc cell-contract/src/main/java/io/jarvis/mobile/cell07/MemoryModels.kt \
    cell-contract/src/main/java/io/jarvis/mobile/cell07/MemoryBridgeContract.kt \
    app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveCellBridge.kt \
    tests/kotlin/CognitiveCellBridgeTest.kt -include-runtime -d "$tmp/cognitive-cell.jar"
java -jar "$tmp/cognitive-cell.jar"
