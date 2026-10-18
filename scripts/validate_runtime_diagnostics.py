#!/usr/bin/env python3
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]

def read(path: str) -> str:
    target = ROOT / path
    if not target.exists():
        return ""
    return target.read_text(encoding="utf-8")

checks = []

def require(condition: bool, message: str) -> None:
    if not condition:
        checks.append(message)

diagnostics = read("app/src/main/java/io/jarvis/mobile/diagnostics/RuntimeDiagnostics.kt")
voice = read("app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt")
controller = read("app/src/main/java/io/jarvis/mobile/voice/VoiceController.kt")
main = read("app/src/main/java/io/jarvis/mobile/MainActivity.kt")
runtime = read("app/src/main/java/io/jarvis/mobile/agent/runtime/AgentRuntime.kt")

require("class RuntimeDiagnostics" in diagnostics, "RuntimeDiagnostics must exist")
manifest = read("app/src/main/AndroidManifest.xml")
require("android.permission.ACCESS_NETWORK_STATE" in manifest,
        "Network snapshot must use existing ACCESS_NETWORK_STATE permission")
require('"Network snapshot"' in diagnostics and "ConnectivityManager" in diagnostics
        and "getNetworkCapabilities(" in diagnostics and "NET_CAPABILITY_VALIDATED" in diagnostics,
        "Self-test must show passive default-network capability snapshot")
require("bindProcessToNetwork(" not in diagnostics and "requestNetwork(" not in diagnostics
        and "openConnection(" not in diagnostics,
        "Passive network self-test must never alter routing or make HTTP requests")
for token in ["PASS", "FAIL", "BLOCKED", "NOT_CONFIGURED"]:
    require(token in diagnostics, f"Diagnostics must support {token}")
for token in ["RECORD_AUDIO", "JarvisAccessibilityService", "JarvisNotificationListenerService", "ScreenCaptureService", "ENROLLMENT_ONLY", "OpenAI"]:
    require(token in diagnostics, f"Diagnostics must inspect {token}")
require("ERROR_NO_MATCH" in diagnostics or "NO_MATCH" in diagnostics, "Diagnostics must name SpeechRecognizer error 7 / NO_MATCH")
require("recordVoiceError" in diagnostics, "Diagnostics must record voice errors")
require("recordVoiceError" in voice, "VoiceForegroundService must feed errors into diagnostics")
for name, source in [("VoiceController", controller), ("VoiceForegroundService", voice)]:
    require("diagnostics.recordVoiceError(error)" in source, f"{name} must record recognition errors")
    require("diagnostics.recordVoiceSuccess()" in source, f"{name} must record nonempty recognition success")
require("KEY_NO_MATCH" in diagnostics and "error == SpeechRecognizer.ERROR_NO_MATCH" in diagnostics,
        "NO_MATCH must increment a separate counter")
require("file.writeText(report)" in diagnostics, "Diagnostics must test internal report storage")
for forbidden in ["requestPermissions(", "createScreenCaptureIntent(", "startActivity(",
                  "engine.execute(", "accessToken", "session.subject", "Log."]:
    require(forbidden not in diagnostics, f"Passive diagnostics must not use {forbidden}")
require("RuntimeDiagnostics" in main, "MainActivity must expose runtime diagnostics")
require("BuildConfig.BUILD_REF" in diagnostics, "Self-test must expose the exact APK build ref")
require('append("\\nСборка: ").append(BuildConfig.BUILD_REF)' in main, "Main UI must expose the exact build ref")
require('"Runtime load"' in diagnostics and "Debug.getPss()" in diagnostics,
        "Self-test must report passive process memory telemetry")
require('"Voice mode"' in diagnostics and "VoiceForegroundService.serviceRunning" in diagnostics,
        "Self-test must report whether persistent voice mode is active")
require("AgentExecutionGate.isBusy()" in diagnostics,
        "Self-test must report whether an agent execution is in flight")
require('"OpenAI telemetry"' in diagnostics and "OpenAiCommandMetrics.snapshot()" in diagnostics,
        "Self-test must report OpenAI request telemetry")
for name, source in [("MainActivity", main), ("VoiceForegroundService", voice)]:
    require("AgentRuntime.plan(" in source and "AgentRuntime.executeLocal(" in source,
            f"{name} must feed both cloud and local commands through shared metrics")
require("OpenAiCommandMetrics.record" in runtime
        and "requestCount = outcome.openAiRequestCount" in runtime
        and "requestCount = 0" in runtime,
        "Shared command runtime must preserve per-command OpenAI telemetry")
require("Self-test" in main or "SELF-TEST" in main, "UI must expose a Self-test control")
self_test = main.partition("private fun runSelfTest()")[2].partition("private fun newConversation()")[0]
require("Thread {" in self_test and "RuntimeDiagnostics(this).run()" in self_test,
        "Self-test must run outside the UI thread")
require("runOnUiThread" in self_test and "clipboard.setPrimaryClip" in self_test
        and 'ClipData.newPlainText("Jarvis Self-test", report)' in self_test,
        "Self-test must copy the full report to Clipboard")
require('append("SELF-TEST: готово, лог скопирован в буфер")' in self_test
        and "append(report)" not in self_test,
        "Self-test UI must show only the completion message")

if checks:
    print("RUNTIME DIAGNOSTICS CONTRACT: FAIL")
    for item in checks:
        print(" - " + item)
    sys.exit(1)

print("RUNTIME DIAGNOSTICS CONTRACT: PASS")
