#!/usr/bin/env python3
"""Source boundary for the isolated Lab cognitive/CELL inspection, not a device test."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
cognitive = root / "app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive"
bridge = (cognitive / "CognitiveCellBridge.kt").read_text()
adapter = (cognitive / "CognitiveCellAndroidInspection.kt").read_text()

assert "const val LIVE_INTEGRATION_ENABLED: Boolean = false" in bridge
assert "RuntimeVerdict.Disabled" in bridge
assert "inspectionWorker.execute" in bridge
assert "bridge.requestContext(query)" in bridge
assert "MemoryResult.Unavailable" in bridge
assert 'Thread(task, "jarvis-cell-readonly-lab")' in bridge
assert "LabCellMemory.get(appContext).bridge" in adapter
assert "CognitiveCellBridge.inspectReadOnly(" in adapter

for path in (
    "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt",
    "app/src/main/java/io/jarvis/mobile/agent/runtime/AgentRuntime.kt",
    "app/src/main/java/io/jarvis/mobile/agent/AgentOrchestrator.kt",
    "app/src/main/java/io/jarvis/mobile/MainActivity.kt",
    "app/src/main/java/io/jarvis/mobile/openai/OpenAiClient.kt",
):
    source = (root / path).read_text()
    assert "CognitiveCellBridge" not in source and "CognitiveCellAndroidInspection" not in source, path
for forbidden in ("ActionEngine", "OwnerGate", "OpenAiClient", "ConversationStore", "dispatch(", "startForegroundService("):
    assert forbidden not in bridge and forbidden not in adapter, forbidden
print("COGNITIVE CELL GATE STATIC: PASS (isolated, default OFF)")
