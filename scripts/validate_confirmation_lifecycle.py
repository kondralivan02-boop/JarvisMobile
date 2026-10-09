#!/usr/bin/env python3
"""Static confirmation lifecycle contract; host and device tests still required."""
from pathlib import Path

root = Path(__file__).resolve().parents[1] / "app/src/main/java/io/jarvis/mobile"
gate = (root / "agent/ConfirmationTicketGate.kt").read_text(encoding="utf-8")
cancel = (root / "agent/AgentCommandCancellation.kt").read_text(encoding="utf-8")
ui = (root / "MainActivity.kt").read_text(encoding="utf-8")
voice = (root / "voice/VoiceForegroundService.kt").read_text(encoding="utf-8")

assert "fun issue(action: Action): Ticket" in gate
assert "fun consume(ticket: Ticket?, action: Action): Boolean" in gate
assert "pending = null" in gate and "@Synchronized" in gate
assert "AgentCommandCancellation.isActive(ticket.cancellationEpoch)" in gate
assert "ConfirmationTicketGate.invalidateAll()" in cancel, "Global cancellation must revoke confirmation"
for name, source in (("text", ui), ("voice", voice)):
    assert "ConfirmationTicketGate::issue" in source, f"{name}: ticket must be created"
    assert "ConfirmationTicketGate.consume(pendingConfirmationTicket, pending)" in source, (
        f"{name}: stale confirmation must not execute")
    assert "ConfirmationTicketGate.discard(pendingConfirmationTicket)" in source, (
        f"{name}: abandoned confirmation must be invalidated")
    assert source.find("ConfirmationTicketGate.consume(pendingConfirmationTicket, pending)") < source.find(
        "AgentRuntime.confirm("), f"{name}: consumption must precede Android execution"
    assert "pendingConfirmationTicket = null" in source
assert "fun resetForTest()" in gate
print("CONFIRMATION LIFECYCLE CONTRACT: PASS (static source check)")
