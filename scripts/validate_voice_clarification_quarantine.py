#!/usr/bin/env python3
"""Fail the Lab build if shadow-only voice turns can reach cloud/Android routes.

This is a static source contract, not a JVM, Gradle or device test.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
voice = (ROOT / "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt").read_text()
shadow = (ROOT / "app/src/main/java/io/jarvis/mobile/voice/VoiceClarificationShadow.kt").read_text()
trace = (ROOT / "app/src/main/java/io/jarvis/mobile/diagnostics/VoiceTaskTrace.kt").read_text()

start = "private fun executeCommand(command: String) {"
end = "private fun loadModelIfPossible()"
assert voice.count(start) == 1 and voice.count(end) == 1, "VOICE_SHADOW: command anchors"
body = voice.split(start, 1)[1].split(end, 1)[0]

before = "val quarantineBefore = VoiceClarificationShadow.shouldQuarantine(command)"
observe = "VoiceClarificationShadow.observeAccepted(command,"
guard = "if (quarantineBefore || shadowMeaning != null ||"
after = "VoiceClarificationShadow.shouldQuarantine(command)) {"
route = "val localMatch = AgentRuntime.matchLocal(command)"
auth = "auth.existingSession()"
cloud = "AgentRuntime.plan("
for anchor in (before, observe, guard, after, route, auth, cloud):
    assert anchor in body, f"VOICE_SHADOW: missing {anchor}"
assert body.index(before) < body.index(observe) < body.index(guard) < body.index(after) < body.index(route) < body.index(auth) < body.index(cloud), (
    "VOICE_SHADOW: shadow quarantine must precede routing, auth and cloud"
)
blocked = body[body.index(guard):body.index(route)]
for required in (
    "VoiceTaskTrace.Event.SHADOW_ONLY",
    "VoiceTaskTrace.Evidence.BLOCKED",
    "TaskEvidenceLedger.blocked(traceId)",
    "scheduleListen(250L)",
):
    assert required in blocked, f"VOICE_SHADOW: missing terminal evidence/rearm {required}"
assert re.search(r"(?m)^\\s*return\\s*$", blocked), "VOICE_SHADOW: missing terminal return"
for forbidden in ("AgentRuntime.matchLocal(", "AgentRuntime.plan(", "ownerGate.", "orchestrator."):
    assert forbidden not in blocked, f"VOICE_SHADOW: execution in quarantine: {forbidden}"

for required in (
    "fun shouldQuarantine(command: String): Boolean",
    '!BuildConfig.APPLICATION_ID.endsWith(".lab")',
    "!BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED",
    "!LocalBrainShadowObserver.enabled()",
    "val volumePrefix = firstTurns.any",
    'val quantityPrefix = text.startsWith("на ")',
    "return volumePrefix || quantityPrefix",
):
    assert required in shadow, f"VOICE_SHADOW: missing OFF/fail-closed gate {required}"
assert "SHADOW_ONLY" in trace, "VOICE_SHADOW: no distinct non-execution diagnostic"
print("VOICE_CLARIFICATION_QUARANTINE_STATIC_PASS")
