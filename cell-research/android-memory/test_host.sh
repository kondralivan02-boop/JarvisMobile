#!/usr/bin/env bash
# Manual only. Must run from an authorized checkout of the pinned JarvisMobile tree.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
LAB="$ROOT/cell-research/android-memory"
KOTLIN_SRC="$ROOT/app/src/main/java/io/jarvis/mobile"
for f in \
  "$KOTLIN_SRC/agent/Action.kt" \
  "$KOTLIN_SRC/diagnostics/LocalActionEvidence.kt" \
  "$KOTLIN_SRC/diagnostics/VoiceTaskTrace.kt" \
  "$KOTLIN_SRC/agent/runtime/TaskEvidenceLedger.kt"; do
  if [[ ! -f "$f" ]]; then echo "BLOCKED: missing actual Jarvis source $f" >&2; exit 3; fi
done
if ! command -v kotlinc >/dev/null 2>&1; then
  echo 'BLOCKED: kotlinc unavailable' >&2; exit 3
fi
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
kotlinc "$LAB/src/ExperienceJournal.kt" "$LAB/src/JarvisReceiptMapper.kt" \
  "$LAB/src/AcceptedReceiptBridge.kt" "$LAB/src/BoundedExperienceWriter.kt" \
  "$KOTLIN_SRC/agent/Action.kt" "$KOTLIN_SRC/diagnostics/LocalActionEvidence.kt" \
  "$KOTLIN_SRC/diagnostics/VoiceTaskTrace.kt" \
  "$KOTLIN_SRC/agent/runtime/TaskEvidenceLedger.kt" \
  "$LAB/tests/ExperienceJournalJvmTest.kt" \
  "$LAB/tests/LedgerAcceptanceJvmTest.kt" \
  "$LAB/src/LabEvidenceReceiptPort.kt" \
  "$LAB/tests/LabEvidencePortJvmTest.kt" \
  "$LAB/tests/AcceptedBridgeJvmTest.kt" \
  "$LAB/tests/ConfirmedCloudFollowUpJvmTest.kt" \
  "$LAB/tests/EraseQueueBarrierJvmTest.kt" -include-runtime -d "$TMP/experience-tests.jar"
java -cp "$TMP/experience-tests.jar" io.jarvis.mobile.cellresearch.ExperienceJournalJvmTest

java -cp "$TMP/experience-tests.jar" io.jarvis.mobile.cellresearch.LedgerAcceptanceJvmTest

java -cp "$TMP/experience-tests.jar" io.jarvis.mobile.cellresearch.AcceptedBridgeJvmTest

java -cp "$TMP/experience-tests.jar" io.jarvis.mobile.cellresearch.LabEvidencePortJvmTest

java -cp "$TMP/experience-tests.jar" io.jarvis.mobile.cellresearch.ConfirmedCloudFollowUpJvmTest

java -cp "$TMP/experience-tests.jar" io.jarvis.mobile.cellresearch.EraseQueueBarrierJvmTest
