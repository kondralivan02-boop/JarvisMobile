#!/usr/bin/env bash
# Manual-only test. Android API STUBS, not Android SDK or device/Keystore verification.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
LAB="$ROOT/cell-research/android-memory"
SRC="$ROOT/app/src/main/java/io/jarvis/mobile"
for f in "$SRC/agent/Action.kt" "$SRC/diagnostics/LocalActionEvidence.kt" \
    "$SRC/diagnostics/VoiceTaskTrace.kt" "$SRC/agent/runtime/TaskEvidenceLedger.kt"; do
  [[ -f "$f" ]] || { echo "BLOCKED missing Jarvis source $f" >&2; exit 3; }
done
command -v kotlinc >/dev/null || { echo 'BLOCKED no kotlinc' >&2; exit 3; }
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
kotlinc \
  "$SRC/agent/Action.kt" "$SRC/diagnostics/LocalActionEvidence.kt" \
  "$SRC/diagnostics/VoiceTaskTrace.kt" "$SRC/agent/runtime/TaskEvidenceLedger.kt" \
  "$LAB/src/ExperienceJournal.kt" "$LAB/src/JarvisReceiptMapper.kt" \
  "$LAB/src/AcceptedReceiptBridge.kt" "$LAB/src/BoundedExperienceWriter.kt" \
  "$LAB/src/LabEvidenceReceiptPort.kt" \
  "$LAB/android/LabExperienceFactory.kt" "$LAB/android/LabExperienceRuntime.kt" \
  "$LAB/tests/android-stubs/Context.kt" "$LAB/tests/android-stubs/Keystore.kt" \
  "$LAB/tests/LabExperienceRuntimeStubJvmTest.kt" \
  -include-runtime -d "$TMP/cell-android-stubs.jar"
java -cp "$TMP/cell-android-stubs.jar" io.jarvis.mobile.cellresearch.android.LabExperienceRuntimeStubJvmTest
