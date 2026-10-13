#!/usr/bin/env bash
set -euo pipefail
repo="$(git rev-parse --show-toplevel)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
# Original approved components, not recreated simplified models.
git -C "$repo" show a0f809afad99e8a3098df7eda86985d0afedca03:cell-research/android-memory/src/ExperienceJournal.kt > "$tmp/ExperienceJournal.kt"
git -C "$repo" show dde9dfc5a72bf3a21daac4cd58ad19c63e03e33c:cell-research/lab-memory-adapter/src/LabMemoryAdapter.kt > "$tmp/LabMemoryAdapter.kt"
git -C "$repo" show 373bfc1b86ec22b64f45dce371b6cc9dc4783fab:cell-research/memory-contract-gate/src/MemoryContract.kt > "$tmp/MemoryContract.kt"
git -C "$repo" show 373bfc1b86ec22b64f45dce371b6cc9dc4783fab:cell-research/memory-contract-gate/tests/MockJarvis.kt > "$tmp/MockJarvis.kt"
kotlinc "$tmp/ExperienceJournal.kt" "$tmp/LabMemoryAdapter.kt" "$tmp/MemoryContract.kt" "$tmp/MockJarvis.kt" \
    "$repo/cell-research/lab-integration-harness/tests/AdapterMemoryContract.kt" \
    "$repo/cell-research/lab-integration-harness/tests/LabIntegrationHarnessTest.kt" \
    -include-runtime -d "$tmp/harness.jar"
java -cp "$tmp/harness.jar" io.jarvis.mobile.cellresearch.integration.LabIntegrationHarnessTest
