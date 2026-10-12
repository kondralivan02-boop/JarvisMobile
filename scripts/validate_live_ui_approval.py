#!/usr/bin/env python3
"""Static contract: risk confirmation is bound from one-time ticket to live UI checks.

This cannot substitute for host JVM or Android device execution.
"""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
def read(path):
    return (root / path).read_text(encoding="utf-8")

ticket = read("app/src/main/java/io/jarvis/mobile/agent/ConfirmationTicketGate.kt")
runtime = read("app/src/main/java/io/jarvis/mobile/agent/runtime/AgentRuntime.kt")
orchestrator = read("app/src/main/java/io/jarvis/mobile/agent/AgentOrchestrator.kt")
engine = read("app/src/main/java/io/jarvis/mobile/agent/ActionEngine.kt")
service = read("app/src/main/java/io/jarvis/mobile/accessibility/JarvisAccessibilityService.kt")
policy = read("app/src/main/java/io/jarvis/mobile/agent/ActionSafetyPolicy.kt")
host_test = read("tests/kotlin/CameraObservedTapGateTest.kt")

checks = {
    "ticket binds displayed approval": "val approvedConfirmationText: String? = null" in ticket
        and "photoApproved, confirmationText" in ticket,
    "runtime forwards ticket": "approvedConfirmationText = confirmationTicket.approvedConfirmationText" in runtime,
    "orchestrator forwards approval": "engine.execute(action, cameraCaptureConfirmed, approvedConfirmationText)" in orchestrator,
    "engine has approval parameter": "approvedConfirmationText: String? = null" in engine,
    "engine preflight uses approval": "cameraCaptureConfirmed, approvedConfirmationText)" in engine,
    "engine dispatches proof to click text": "clickText(action.text, cameraCaptureConfirmed, approvedConfirmationText)" in engine,
    "engine dispatches proof to view id": "clickViewId(action.viewId, cameraCaptureConfirmed, approvedConfirmationText)" in engine,
    "engine dispatches proof to tap": "tapWithContext(action, cameraCaptureConfirmed, approvedConfirmationText)" in engine,
    "accessibility rechecks actual node": "ActionSafetyPolicy.canDispatch(action, actualTarget, cameraCaptureConfirmed, approvedConfirmationText)" in service,
    "policy checks live prompt": "return approvedConfirmationText == livePrompt" in policy,
    "tests deny risk replacement": "changed account-delete target" in host_test,
    "tests deny privilege mixing": "photo permission cannot approve delete" in host_test,
}
for name, valid in checks.items():
    if not valid:
        raise AssertionError(name)
print(f"LIVE UI APPROVAL WIRING: PASS {len(checks)}/{len(checks)}")
