#!/usr/bin/env python3
"""Static wiring checks only; these do not replace JVM/Gradle/device tests."""
from pathlib import Path

root = Path(__file__).resolve().parents[1] / "app/src/main/java/io/jarvis/mobile"
ui = (root / "MainActivity.kt").read_text()
voice = (root / "voice/VoiceForegroundService.kt").read_text()
runtime = (root / "agent/runtime/AgentRuntime.kt").read_text()

for name, source in (("UI", ui), ("Voice", voice)):
    for method in ("matchLocal", "executeLocal", "plan", "confirm"):
        assert "AgentRuntime." + method + "(" in source, f"{name}: missing {method}"
    for old in ("LocalCommandRouter.match(", "OpenAiCommandMetrics.record(", "conversationStore.append("):
        assert old not in source, f"{name}: duplicated {old}"
for method in ("orchestrator.run(", "orchestrator.executeConfirmed(", "store.asPairs(16)", "OpenAiCommandMetrics.record("):
    assert method in runtime, f"Runtime missing {method}"
print("SHARED AGENT RUNTIME WIRING: PASS (static source checks)")
