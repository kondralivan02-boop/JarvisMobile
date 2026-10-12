#!/usr/bin/env bash
# CELL-05.9 standalone privacy erase/queue regression; manually run, no CI.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
LAB="$ROOT/cell-research/android-memory"
command -v kotlinc >/dev/null || { echo 'BLOCKED: kotlinc missing' >&2; exit 3; }
command -v java >/dev/null || { echo 'BLOCKED: java missing' >&2; exit 3; }
TEMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TEMP_DIR"' EXIT
kotlinc "$LAB/src/ExperienceJournal.kt" "$LAB/src/BoundedExperienceWriter.kt" \
  "$LAB/tests/EraseQueueBarrierJvmTest.kt" -include-runtime -d "$TEMP_DIR/erase-tests.jar"
java -cp "$TEMP_DIR/erase-tests.jar" io.jarvis.mobile.cellresearch.EraseQueueBarrierJvmTest
