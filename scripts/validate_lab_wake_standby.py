#!/usr/bin/env python3
"""Source-level contract checks; these do not exercise Android runtime."""
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VOICE = ROOT / "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt"
UI = ROOT / "app/src/main/java/io/jarvis/mobile/MainActivity.kt"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"
POLICY = ROOT / "app/src/main/java/io/jarvis/mobile/voice/LabWakeStandbyPolicy.kt"

voice = VOICE.read_text()
ui = UI.read_text()
manifest = MANIFEST.read_text()
policy = POLICY.read_text()

checks = {
    "default opt-in false": '.getBoolean("recovery_enabled", false)' in voice and '.getBoolean("recovery_enabled", false)' in ui,
    "persisted arm state": 'getBoolean("armed", false)' in voice and '.putBoolean("armed", armed)' in ui,
    "explicit start originates visible activity": 'startForegroundService(intent)' in ui,
    "Android sticky restart treated separately": 'StartOrigin.ANDROID_STICKY_RESTART' in voice and 'StartOrigin.EXPLICIT_USER' in voice,
    "fresh system restart requires existing consent": 'LabWakeStandbyPolicy.allowStart(' in voice,
    "OS restart policy is Lab-specific": 'isLab && recoveryEnabled && armed' in policy,
    "service never sticky when unarmed": 'LabWakeStandbyPolicy.keepStarted(' in voice and 'START_NOT_STICKY' in voice,
    "cancel sent to a stopped service does not create an idle service": 'ACTION_CANCEL_COMMAND -> {\n                if (!running) {\n                    stopSelf(startId)' in voice,
    "cancellation preserves listening session": 'ACTION_CANCEL_COMMAND -> {' in voice and 'return standbyReturnMode()' in voice,
    "voice STOP clears consent to recovery": 'ACTION_STOP -> {' in voice and 'standbyPrefs.edit().putBoolean("armed", false).commit()' in voice,
    "user may change recovery policy without starting microphone": 'VoiceForegroundService.serviceRunning' in ui and 'ACTION_STANDBY_CHANGED' in ui,
    "settings event updates service restart mode": 'ACTION_STANDBY_CHANGED -> {' in voice,
    "service does not fetch models before Lab wake": 'LabWakeStandbyPolicy.preloadCloudCatalog(isLabStandby(), isVoiceLocalOnly())' in voice,
    "Lab skips eager catalog": '!isLab && !localOnly' in policy,
    "original typed command route retained": 'AgentRuntime.plan(' in voice and 'AgentRuntime.executeLocal(' in voice,
    "existing wake parser retained": 'VoiceWakePhrase.commandAfterWake(' in voice,
    "existing STOP cancellation retained": 'VoiceStopPhrases.matches(' in voice and 'AgentCommandCancellation.cancel()' in voice,
    "microphone foreground notification retained": 'ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE' in voice and '.setOngoing(true)' in voice,
    "no BOOT_COMPLETED receiver": 'android.intent.action.BOOT_COMPLETED' not in manifest and '<receiver' not in manifest,
    "voice foreground service not exported": 'android:name=".voice.VoiceForegroundService"' in manifest and 'android:exported="false"' in manifest,
}

for label, ok in checks.items():
    print(("PASS" if ok else "FAIL") + " | " + label)
if not all(checks.values()):
    raise SystemExit(1)
print(f"LAB WAKE STANDBY STATIC: PASS; contracts={len(checks)}; android=NOT_RUN")
