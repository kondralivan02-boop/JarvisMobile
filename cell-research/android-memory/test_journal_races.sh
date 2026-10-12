#!/usr/bin/env bash
# CELL-05.6: manual host-only concurrency regression, no Android SDK / Actions.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
LAB="$ROOT/cell-research/android-memory"
command -v kotlinc >/dev/null || { echo 'BLOCKED: no kotlinc' >&2; exit 3; }
command -v java >/dev/null || { echo 'BLOCKED: no java' >&2; exit 3; }
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
kotlinc "$LAB/src/ExperienceJournal.kt" \
        "$LAB/tests/JournalMultiInstanceRaceJvmTest.kt" \
        "$LAB/tests/OrphanTmpEraseJvmTest.kt" \
        -include-runtime -d "$TMP/cell-journal-race.jar"
java -cp "$TMP/cell-journal-race.jar" \
     io.jarvis.mobile.cellresearch.JournalMultiInstanceRaceJvmTest
java -cp "$TMP/cell-journal-race.jar" \
     io.jarvis.mobile.cellresearch.OrphanTmpEraseJvmTest
