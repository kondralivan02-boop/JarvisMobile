#!/usr/bin/env bash
set -euo pipefail
repo="$(git rev-parse --show-toplevel)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
git -C "$repo" show a0f809afad99e8a3098df7eda86985d0afedca03:cell-research/android-memory/src/ExperienceJournal.kt > "$tmp/ExperienceJournal.kt"
kotlinc "$tmp/ExperienceJournal.kt" \
    "$repo/cell-research/lab-memory-adapter/src/LabMemoryAdapter.kt" \
    "$repo/cell-research/lab-memory-adapter/tests/LabMemoryAdapterTest.kt" \
    -include-runtime -d "$tmp/tests.jar"
java -cp "$tmp/tests.jar" io.jarvis.mobile.cellresearch.adapter.LabMemoryAdapterTest
