#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc app/src/main/java/io/jarvis/mobile/agent/Action.kt \
    app/src/main/java/io/jarvis/mobile/agent/ActionSafetyPolicy.kt \
    app/src/main/java/io/jarvis/mobile/agent/ConfirmationTicketGate.kt \
    app/src/main/java/io/jarvis/mobile/agent/AgentCommandCancellation.kt \
    tests/kotlin/TargetBindingRegressionTest.kt -include-runtime -d "$tmp/target-binding.jar"
java -jar "$tmp/target-binding.jar"
