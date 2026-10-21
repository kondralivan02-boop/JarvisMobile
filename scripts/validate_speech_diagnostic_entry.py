#!/usr/bin/env python3
"""Lab entry wiring checks only; Android fakes/JVM are not device evidence."""
from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
def read(path):
    return (root / path).read_text(encoding="utf-8")

activity = read("app/src/lab/java/io/jarvis/mobile/lab/speech/SpeechDiagnosticActivity.kt")
main = read("app/src/main/java/io/jarvis/mobile/MainActivity.kt")
controller = read("app/src/main/java/io/jarvis/mobile/voice/VoiceController.kt")
service = read("app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt")
session = read("lab-research/speech-engine/kotlin/src/SpeechDiagnosticSession.kt")
manifest = ET.parse(root / "app/src/lab/AndroidManifest.xml")
android = "{http://schemas.android.com/apk/res/android}"
entry = next(x for x in manifest.findall("application/activity") if x.get(android + "name") == ".lab.speech.SpeechDiagnosticActivity")
checks = {
    "non-exported Lab entry, no new permission": entry.get(android + "exported") == "false" and not manifest.findall("uses-permission"),
    "Lab manifest can see TTS engines on Android 11+": any(
        action.get(android + "name") == "android.intent.action.TTS_SERVICE"
        for action in manifest.findall("queries/intent/action")
    ),
    "real adapter caller, explicit enable and start": "LabSpeechCycleAdapter(app" in activity and "session.enable()" in activity and "session.start()" in activity,
    "no transcript state restoration": "isSaveEnabled = false" in activity and "savedInstanceState.get" not in activity and "override fun onSaveInstanceState" not in activity,
    "pause, destroy and focus loss handled": "session.environment(resumed && hasWindowFocus()" in activity and "override fun onPause()" in activity and "session.close()" in activity,
    "permissions and app/platform mute checked": "checkSelfPermission(Manifest.permission.RECORD_AUDIO)" in activity and "isMicrophoneMute" in activity and "LabMicrophonePrivacyGate.MUTED_KEY" in activity,
    "foreground check is bounded and removed on teardown": "main.removeCallbacks(environmentWatch)" in activity and "value.enabled && resumed && !destroyed" in activity and "main.removeCallbacksAndMessages(null)" in activity,
    "legacy idle handoff and auto-start suppression": "voice.retireForLabSpeechDiagnostic()" in main and "if (suppressHandsFreeAfterSpeechDiagnostic) return" in main and "process.experimentHeld()" in main,
    "Activity recreation cannot reset hands-free suppression": "private var suppressHandsFreeAfterSpeechDiagnostic = false" in main[main.index("companion object {"):] and main.count("private var suppressHandsFreeAfterSpeechDiagnostic") == 1,
    "both legacy owners register": "LabAudioOwnership.process.enterLegacy()" in controller and "LabAudioOwnership.process.enterLegacy()" in service,
    "service rejected before initialization and before foreground admission": "if (labAudio == null) { labAudioRejected = true; stopSelf(); return }" in service and "if (labAudioRejected) { stopSelfResult(startId); return START_NOT_STICKY }" in service,
    "legacy native release witness": "whenCurrentTurnWorkerReleased { labAudio?.nativeReleased() }" in service,
    "no persisted enable or permission-grant auto-start": "@Volatile private var enabled = false" in session and "SharedPreferences" not in session and "session.start()" not in activity[activity.index("override fun onRequestPermissionsResult"):],
    "diagnostic has no executor, network, file output or service": all(token not in activity + session + read("lab-research/speech-engine/kotlin/src/DiagnosticSpeechResponder.kt") for token in ("AgentRuntime", "ActionEngine", "AndroidOperationAuthority", "startForegroundService", "FileOutputStream", "HttpURLConnection", "Log.d(")),
}
for name, passed in checks.items():
    assert passed, name
print(f"SPEECH DIAGNOSTIC WIRING: {len(checks)}/{len(checks)} PASS (static only; DEVICE NOT RUN)")
