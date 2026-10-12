#!/usr/bin/env python3
from pathlib import Path

root = Path(__file__).resolve().parent.parent
def read(path):
    return (root / path).read_text(encoding="utf-8")

voice = read("app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt")
main = read("app/src/main/java/io/jarvis/mobile/MainActivity.kt")
trace = read("app/src/main/java/io/jarvis/mobile/diagnostics/VoiceTaskTrace.kt")
engine = read("app/src/main/java/io/jarvis/mobile/agent/ActionEngine.kt")
runtime = voice.split("private fun executeCommand(command: String)", 1)[1]
startup = voice.split("override fun onCreate()", 1)[1].split("override fun onStartCommand", 1)[0]

assert "if (!isVoiceLocalOnly()) loadModelIfPossible()" in startup
assert 'BuildConfig.APPLICATION_ID.endsWith(".lab")' in voice
assert 'getBoolean("local_only", false)' in voice
assert "val cloudDisabled = localMatch == null && isVoiceLocalOnly()" in runtime
blocked = 'if (cloudDisabled) {\n            VoiceTaskTrace.note(traceId, VoiceTaskTrace.Event.CLOUD_DISABLED'
assert blocked in runtime
assert runtime.index(blocked) < runtime.index("auth.existingSession()")
assert runtime.index(blocked) < runtime.index("AgentRuntime.plan(")
routing = runtime.split("val cloudDisabled =", 1)[1].split("// Reject unknown phrases", 1)[0]
assert "VoiceDiagnosticSession.Stage.CLOUD_DISABLED" in routing
assert "VoiceDiagnosticSession.recordRoute(traceId, command, localMatch != null)" in routing
assert routing.index("} else {") < routing.index("VoiceTaskTrace.Event.ROUTE_CLOUD")
assert "TaskEvidenceLedger.Route.CLOUD" in routing
assert "CLOUD_DISABLED" in read("app/src/main/java/io/jarvis/mobile/diagnostics/VoiceDiagnosticSession.kt")
assert "TaskEvidenceLedger.blocked(traceId)" in runtime
assert "VoiceTaskTrace.Event.CLOUD_DISABLED" in runtime
assert "CLOUD_DISABLED" in trace
assert 'putBoolean("local_only", enabled)' in main
assert "Только локальные голосовые команды" in main
assert 'name.trim().equals("Настройки", ignoreCase = true)' in engine
assert "Intent(Settings.ACTION_SETTINGS)" in engine
assert engine.index('name.trim().equals("Настройки"') < engine.index("val pm = context.packageManager", engine.index("private fun openApp("))
assert "val labLocalOnly = BuildConfig.APPLICATION_ID.endsWith(\".lab\")" in main
assert 'getBoolean("local_only", false)' in main
on_create = main.split("override fun onCreate(", 1)[1].split("private fun offerConversationAfterUpdate", 1)[0]
assert "it.subject.isNotBlank() && !labLocalOnly" in on_create
assert "loadModels(it)" in on_create
print("VOICE LOCAL-ONLY WIRING: PASS")
