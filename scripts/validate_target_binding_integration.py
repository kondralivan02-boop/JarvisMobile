#!/usr/bin/env python3
"""Contract: current UI target binding survives planner, one-time ticket and last click."""
from pathlib import Path
r = Path(__file__).resolve().parent.parent
def src(path):
    return (r / "app/src/main/java/io/jarvis/mobile" / path).read_text(encoding="utf-8")
policy = src("agent/ActionSafetyPolicy.kt")
engine = src("agent/ActionEngine.kt")
ticket = src("agent/ConfirmationTicketGate.kt")
orchestrator = src("agent/AgentOrchestrator.kt")
runtime = src("agent/runtime/AgentRuntime.kt")
accessibility = src("accessibility/JarvisAccessibilityService.kt")
ui = src("MainActivity.kt")
voice = src("voice/VoiceForegroundService.kt")
checks = {
    "whole-target digest": 'MessageDigest.getInstance("SHA-256")' in policy,
    "fail closed without digest": "approvedTargetDigest != null && targetDigest(currentTargetDescriptor) == approvedTargetDigest" in policy,
    "generic risk confirmation": "approvedConfirmationText == required" in policy,
    "fresh clickable ancestor": "fun canDispatchObservedClick(" in policy and "riskyParts(actualTargetDescriptor)" in policy,
    "request captures one snapshot": "fun confirmationRequest(" in engine and "val target = actionTargetDescriptor(action)" in engine,
    "request stores digest": "ActionSafetyPolicy.targetDigest(target)" in engine,
    "engine checks fingerprint": "ActionSafetyPolicy.approvedTargetMatches(" in engine,
    "engine checks confirmation": "ActionSafetyPolicy.canDispatch(" in engine,
    "engine rechecks tap": engine.count("ActionSafetyPolicy.approvedTargetMatches(") >= 2,
    "accessibility rechecks target": "ActionSafetyPolicy.approvedTargetMatches(" in accessibility,
    "accessibility checks parent": "ActionSafetyPolicy.canDispatchObservedClick(" in accessibility,
    "ticket retains fingerprint": "val approvedTargetDigest: String? = null" in ticket,
    "ticket remains one shot": "pending = null" in ticket and "consumeAt(" in ticket,
    "planner emits bound request": "engine.confirmationRequest(" in orchestrator and "confirmationTargetDigest = confirmation.targetDigest" in orchestrator,
    "planner passes digest to engine": "engine.execute(action, cameraCaptureConfirmed, approvedConfirmationText, approvedTargetDigest)" in orchestrator,
    "runtime binds ticket to executor": "approvedTargetDigest = confirmationTicket.approvedTargetDigest" in runtime,
    "text channel preserves binding": "outcome.confirmationTargetDigest" in ui,
    "voice channel preserves binding": "outcome.confirmationTargetDigest" in voice,
    "no ticketless direct camera bypass": "cameraCaptureConfirmed || !isCameraCaptureAction" not in policy
}
for name, ok in checks.items():
    assert ok, "TARGET BINDING WIRING FAIL: " + name
print(f"TARGET BINDING WIRING: {len(checks)}/{len(checks)} PASS")
