#!/usr/bin/env python3
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
ACTION = ROOT / "app/src/main/java/io/jarvis/mobile/agent/Action.kt"
RECEIPT = ROOT / "app/src/main/java/io/jarvis/mobile/agent/runtime/ActionReceipt.kt"
LEDGER = ROOT / "app/src/main/java/io/jarvis/mobile/agent/runtime/TaskEvidenceLedger.kt"
ORCH = ROOT / "app/src/main/java/io/jarvis/mobile/agent/AgentOrchestrator.kt"
VOICE = ROOT / "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt"
RUNNER = ROOT / "scripts/test_task_evidence_ledger.sh"
TEST = ROOT / "tests/kotlin/TaskEvidenceLedgerTest.kt"

texts = {p: p.read_text(encoding="utf-8") for p in (
    ACTION, RECEIPT, LEDGER, ORCH, VOICE, RUNNER, TEST
)}
action = texts[ACTION]
receipt = texts[RECEIPT]
ledger = texts[LEDGER]
orch = texts[ORCH]
voice = texts[VOICE]
runner = texts[RUNNER]
test = texts[TEST]

errors = []

def require(ok: bool, message: str) -> None:
    if not ok:
        errors.append(message)

action_names = re.findall(
    r"(?:data class|data object)\s+([A-Z][A-Za-z0-9_]*)",
    action,
)
kind_match = re.search(
    r"enum class Kind\s*\{(?P<body>.*?)\n\s*\}",
    receipt,
    flags=re.S,
)
receipt_kinds = []
if kind_match:
    receipt_kinds = [
        item.strip()
        for item in kind_match.group("body").split(",")
        if item.strip()
    ]

require(
    len(action_names) == len(receipt_kinds),
    f"ActionReceipt.Kind must stay exhaustive: actions={len(action_names)} kinds={len(receipt_kinds)}",
)
for name in action_names:
    require(
        f"Action.{name}" in receipt,
        f"ActionReceipt.kindOf must reference Action.{name}",
    )

require(
    not re.search(
        r"val\s+(?:text|message|query|number|coordinates|resultText|userText)\b",
        receipt,
    ),
    "ActionReceipt must not retain raw action arguments or user/model text",
)
require(
    "val actionReceipts: List<ActionReceipt> = emptyList()" in orch,
    "AgentOrchestrator.Outcome must expose typed actionReceipts",
)
require(
    "ActionReceipt.fromExecution(" in orch,
    "AgentOrchestrator must emit a receipt for executed Android actions",
)
require(
    "ActionReceipt.Kind.OPEN_APP" in orch
    and "ActionReceipt.Kind.OPEN_NOTIFICATION" in orch
    and "confirmedAfterObservation()" in orch,
    "Observed app/notification transitions must be able to promote their receipt",
)
run_start = orch.find("    fun run(")
run_end = orch.find("    private fun confirmLatestReceipt", run_start)
require(run_start >= 0 and run_end > run_start, "AgentOrchestrator.run boundaries not found")
if run_start >= 0 and run_end > run_start:
    require(
        "return Outcome(" not in orch[run_start:run_end],
        "Every return from AgentOrchestrator.run must use the receipt-preserving outcome helper",
    )

require(
    "fun cloudResult(" in ledger
    and "classifyCloudReceipts(" in ledger,
    "TaskEvidenceLedger must aggregate typed cloud receipts",
)
for marker in (
    "VoiceTaskTrace.Evidence.CANCELLED in evidence",
    "VoiceTaskTrace.Evidence.BLOCKED in evidence",
    "VoiceTaskTrace.Evidence.FAILED in evidence",
):
    require(marker in ledger, f"Missing cloud evidence aggregation rule: {marker}")
require(
    "actionCount: Int = 0" in ledger
    and "confirmedActionCount: Int = 0" in ledger,
    "Ledger must retain privacy-safe action proof counts separately from task status",
)
require(
    "TaskContract/CompletionVerifier" in ledger
    and "evidence.all { it == VoiceTaskTrace.Evidence.STATE_CONFIRMED }" not in ledger,
    "Confirmed actions must not promote a cloud task without an independent completion contract",
)

require(
    "outcome.actionReceipts" in voice
    and "TaskEvidenceLedger.cloudResult(" in voice,
    "Voice cloud path must use typed action receipts",
)
require(
    "TaskEvidenceLedger.modelReturned(traceId)" not in voice,
    "Voice cloud path must not fall back to untyped modelReturned evidence",
)
require(
    "ActionReceipt.kt" in runner,
    "Task evidence JVM runner must compile ActionReceipt.kt",
)
for marker in (
    "classifyCloudReceipts(emptyList())",
    "classifyCloudReceipts(listOf(cloudTorch))",
    "classifyCloudReceipts(listOf(cloudTorch, cloudHome))",
    "cloudResult(153, listOf(cloudTorch))",
    "confirmedActionCount == 1",
):
    require(marker in test, f"Missing typed cloud receipt regression test: {marker}")

if errors:
    print("CLOUD ACTION RECEIPTS CONTRACT: FAIL")
    for item in errors:
        print(" - " + item)
    sys.exit(1)

print(
    "CLOUD ACTION RECEIPTS CONTRACT: PASS "
    f"({len(action_names)} action kinds, typed voice cloud evidence)"
)
