#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
command -v git >/dev/null || { echo "BLOCKED: git is required" >&2; exit 2; }
command -v kotlinc >/dev/null || { echo "BLOCKED: kotlinc is required" >&2; exit 2; }
command -v java >/dev/null || { echo "BLOCKED: java is required" >&2; exit 2; }
shadow_commit=778af13155108e2600795cd54cacfead420d5f61
shadow_path=app/src/main/java/io/jarvis/mobile/agent/runtime/TaskContext.kt
shadow_blob=ee8a6ff8d9034970f7473bba5e86faa5324ab0d3
if ! git -C "$repo_root" cat-file -e "$shadow_commit:$shadow_path" 2>/dev/null; then
  echo "BLOCKED: pinned shadow commit unavailable locally: $shadow_commit" >&2
  echo "Fetch this commit explicitly; do not merge/cherry-pick its branch." >&2
  exit 2
fi
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
git -C "$repo_root" show "$shadow_commit:$shadow_path" > "$tmp/TaskContext.kt"
actual_blob="$(git hash-object "$tmp/TaskContext.kt")"
if [[ "$actual_blob" != "$shadow_blob" ]]; then
  echo "BLOCKED: TaskContext source changed: $actual_blob" >&2
  exit 2
fi
bridge="$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/TaskContinuityBridge.kt"
owner="$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/TaskOwnershipContract.kt"
gate="$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/TaskOwnedReasoningGate.kt"
meaning="$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveVolumeMeaningPort.kt"
# Separate, pinned shadow source is compiled into a disposable JVM test JAR only.
kotlinc \
  "$repo_root/app/src/main/java/io/jarvis/mobile/agent/Action.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/agent/ConfirmationTicketGate.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/agent/AgentCommandCancellation.kt" \
  "$tmp/TaskContext.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/diagnostics/VoiceTaskTrace.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/diagnostics/LocalActionEvidence.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/agent/runtime/CompletionVerifier.kt" \
  "$repo_root/app/src/main/java/io/jarvis/mobile/agent/runtime/TaskEvidenceLedger.kt" \
  "$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/GoalReasoningCore.kt" \
  "$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveAttentionGate.kt" \
  "$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveStepHandoff.kt" \
  "$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveEvidenceReview.kt" \
  "$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/IsolatedCognitiveCycle.kt" \
  "$bridge" \
  "$owner" \
  "$meaning" \
  "$repo_root/app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/CognitiveMeaningSnapshotBridge.kt" \
  "$gate" \
  "$repo_root/tests/kotlin/TaskContinuityRealTaskContextTest.kt" \
  "$repo_root/tests/kotlin/StageCVerticalSignalFlowTest.kt" \
  "$repo_root/tests/kotlin/CognitiveVolumeMeaningPortTest.kt" \
  "$repo_root/tests/kotlin/CognitiveVolumeWorldBoundContractTest.kt" \
  "$repo_root/tests/kotlin/CognitiveVolumeWorldMutationContractTest.kt" \
  "$repo_root/tests/kotlin/CognitiveVolumeSameSizeMutationContractTest.kt" \
  "$repo_root/tests/kotlin/CognitiveMeaningSnapshotBridgeTest.kt" \
  "$repo_root/tests/kotlin/TaskOwnedReasoningGateTest.kt" \
  "$repo_root/tests/kotlin/StageCHardeningAuditTest.kt" \
  "$repo_root/tests/kotlin/StageCResidualHardeningTest.kt" \
  -include-runtime -d "$tmp/task-continuity-real-shadow.jar"
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.TaskContinuityRealTaskContextTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.StageCVerticalSignalFlowTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.CognitiveVolumeMeaningPortTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.CognitiveVolumeWorldBoundContractTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.CognitiveVolumeWorldMutationContractTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.CognitiveVolumeSameSizeMutationContractTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.CognitiveMeaningSnapshotBridgeTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.TaskOwnedReasoningGateTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.StageCHardeningAuditTestKt
java -cp "$tmp/task-continuity-real-shadow.jar" io.jarvis.mobile.agent.runtime.cognitive.StageCResidualHardeningTestKt
kotlinc "$owner" \
  "$repo_root/tests/kotlin/TaskOwnershipContractTest.kt" \
  "$repo_root/tests/kotlin/TaskOwnershipContractAuditTest.kt" \
  -include-runtime -d "$tmp/task-ownership-contract.jar"
java -cp "$tmp/task-ownership-contract.jar" io.jarvis.mobile.agent.runtime.cognitive.TaskOwnershipContractTestKt
java -cp "$tmp/task-ownership-contract.jar" io.jarvis.mobile.agent.runtime.cognitive.TaskOwnershipContractAuditTestKt
