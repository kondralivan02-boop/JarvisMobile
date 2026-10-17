#!/usr/bin/env python3
"""Static Lab-only PCM-health wiring checks (NOT an Android/device test)."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
pcm = (root / "app/src/main/java/io/jarvis/mobile/hearing/AndroidPcmSource.kt").read_text()
diag = (root / "app/src/main/java/io/jarvis/mobile/diagnostics/RuntimeDiagnostics.kt").read_text()
voice = (root / "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt").read_text()
trace = (root / "app/src/main/java/io/jarvis/mobile/hearing/CaptureHealthTrace.kt").read_text()
events = (root / "app/src/main/java/io/jarvis/mobile/diagnostics/VoiceTaskTrace.kt").read_text()
manifest = (root / "app/src/main/AndroidManifest.xml").read_text()

checks = {
    "Lab gate": 'BuildConfig.APPLICATION_ID.endsWith(".lab")' in pcm,
    "Capture start evidence": "CaptureHealthTrace.recording()" in pcm,
    "Capture PCM counters": "CaptureHealthTrace.read(n, hasNonzero)" in pcm,
    "OS silencing API gate": "Build.VERSION.SDK_INT < 29" in pcm,
    "OS silencing source": "activeRecordingConfiguration?.isClientSilenced" in pcm,
    "Known errors retained": "CaptureHealthTrace.failure(n)" in pcm,
    "Release always recorded": "CaptureHealthTrace.closed()" in pcm,
    "No PCM stored": "ShortArray" not in trace and "ByteArray" not in trace,
    "No raw amplitudes retained": "val peak:" not in trace and "val rms:" not in trace,
    "OS vs silence distinguished": "zero-filled read is NOT evidence" in trace,
    "Live report": "CaptureHealthTrace.diagnostic(capture)" in diag,
    "Detailed journal": "[LIVE PCM CAPTURE / PROCESS-LOCAL]" in diag,
    "Process identity": "android.os.Process.myPid()" in diag,
    "Guard diagnostic": "VoiceTaskTrace.Event.LISTEN_DEFERRED" in voice,
    "Guard event defined": "LISTEN_DEFERRED" in events,
    "Notification after first frame": 'updateNotification("Слушаю «" + wakeLabel() + "»")' in voice,
    "Foreground microphone service kept": 'android:foregroundServiceType="microphone"' in manifest,
    "No new sensitive Android permissions": "WAKE_LOCK" not in manifest and "BOOT_COMPLETED" not in manifest,
}
for title, ok in checks.items():
    print(f'{"PASS" if ok else "FAIL"} | {title}')
if not all(checks.values()):
    raise SystemExit(1)
print(f'LAB LIVE MIC STATIC: PASS {len(checks)}/{len(checks)}')
