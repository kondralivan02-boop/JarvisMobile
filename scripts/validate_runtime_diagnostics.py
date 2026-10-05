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
main = read("app/src/main/java/io/jarvis/mobile/MainActivity.kt")

require("class RuntimeDiagnostics" in diagnostics, "RuntimeDiagnostics must exist")
for token in ["PASS", "FAIL", "BLOCKED", "NOT_CONFIGURED"]:
    require(token in diagnostics, f"Diagnostics must support {token}")
for token in ["RECORD_AUDIO", "JarvisAccessibilityService", "JarvisNotificationListenerService", "ScreenCaptureService", "ENROLLMENT_ONLY", "OpenAI"]:
    require(token in diagnostics, f"Diagnostics must inspect {token}")
require("ERROR_NO_MATCH" in diagnostics or "NO_MATCH" in diagnostics, "Diagnostics must name SpeechRecognizer error 7 / NO_MATCH")
require("recordVoiceError" in diagnostics, "Diagnostics must record voice errors")
require("recordVoiceError" in voice, "VoiceForegroundService must feed errors into diagnostics")
require("RuntimeDiagnostics" in main, "MainActivity must expose runtime diagnostics")
require("Self-test" in main or "SELF-TEST" in main, "UI must expose a Self-test control")

if checks:
    print("RUNTIME DIAGNOSTICS CONTRACT: FAIL")
    for item in checks:
        print(" - " + item)
    sys.exit(1)

print("RUNTIME DIAGNOSTICS CONTRACT: PASS")
