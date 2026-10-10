#!/usr/bin/env python3
"""Cross-PR static contract. Does not replace Android build or device tests."""
from pathlib import Path

root = Path(__file__).resolve().parents[1] / "app/src/main/java/io/jarvis/mobile"
ui = (root / "MainActivity.kt").read_text(encoding="utf-8")
voice = (root / "voice/VoiceForegroundService.kt").read_text(encoding="utf-8")
agent = root / "agent"
runtime = (agent / "runtime/AgentRuntime.kt").read_text(encoding="utf-8")
proof = (agent / "runtime/CompletionVerifier.kt").read_text(encoding="utf-8")
tickets = (agent / "ConfirmationTicketGate.kt").read_text(encoding="utf-8")
cancel = (agent / "AgentCommandCancellation.kt").read_text(encoding="utf-8")
camera = (agent / "ActionSafetyPolicy.kt").read_text(encoding="utf-8")
classifier = (agent / "intent/CommandIntent.kt").read_text(encoding="utf-8")
diagnostics = (root / "diagnostics/RuntimeDiagnostics.kt").read_text(encoding="utf-8")

def require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)

require("(?U)" not in classifier, "Android-incompatible inline regex flag returned")
require("fun recordAgentFailure(" in diagnostics, "No sanitized agent crash trace")
for name, source, stage in (
    ("UI", ui, "TEXT"),
    ("Voice", voice, "VOICE"),
):
    require("RuntimeDiagnostics.AgentFailureStage." + stage in source,
            name + ": missing agent failure diagnostics")
    require(source.count("AgentRuntime.confirm(") == 1,
            name + ": unexpected confirmation execution path")
    require(source.count("ConfirmationTicketGate.consume(confirmationTicket, pending)") == 1,
            name + ": missing or duplicate approval gate")
    approval_start = source.index("ConfirmationTicketGate.consume(confirmationTicket, pending)")
    approval_end = source.index("AgentRuntime.confirm(", approval_start)
    require(approval_start < approval_end,
            name + ": Android action may execute before consuming approval")
    require("val cancellationEpoch = confirmationTicket.cancellationEpoch" in
            source[approval_start:approval_end],
            name + ": approved work must retain the original ticket epoch")
    require("confirmationTicket = confirmationTicket" in source[approval_end:],
            name + ": confirmation execution must carry the consumed camera-scoped ticket")
    require("ConfirmationTicketGate.issue(it, cancellationEpoch, outcome.confirmationText)" in source,
            name + ": approval ticket must bind command epoch and actual user prompt")
    require("ConfirmationTicketGate.invalidateAll()" in source,
            name + ": new commands do not supersede old approvals")
    require("CompletionVerifier.local(" in source,
            name + ": confirmed action reply does not use typed proof")
require("ConfirmationTicketGate.invalidateAll()" in cancel,
        "Cancellation does not revoke cross-channel approvals")
require("if (!AgentCommandCancellation.isActive(expectedEpoch)) return null" in tickets,
        "Late model replies may mint new approval tickets")
require("CompletionVerifier.local(match.action, result, match.successReply)" in runtime,
        "Local fast path bypasses evidence gate")
require("VoiceTaskTrace.Evidence.STATE_CONFIRMED -> confirmedReply" in proof,
        "Unverified action may be announced as done")
require("captureDescriptor(action.text, targetDescriptor)" in camera
        and "captureDescriptor(action.viewId, targetDescriptor)" in camera,
        "Capture safety does not include requested action identifier")
require('it == "фото" || it == "photo"' in camera,
        "Short camera shutter labels no longer require consent")
require('else -> "Готово"' not in voice
        and '"Ответ пустой. Выполнение команды не подтверждено."' in voice,
        "Blank model reply is incorrectly voiced as a completed action")
print("LAB CROSS-PR INTEGRATION CONTRACT: PASS (static source checks only)")
