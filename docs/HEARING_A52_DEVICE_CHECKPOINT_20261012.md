# JarvisLab A52 hearing: 2026-10-12 checkpoint

## Real device evidence (APK 2731cb8, 11:03:33 local report)

Samsung Galaxy A52, Android 14, sdk 34. Security LOCKED, OwnerGate
AUTHORIZED, microphone granted, Accessibility and Notification Listener connected.

- Lab local hearing enabled, system SpeechRecognizer fallback enabled.
- 30 cumulative local hearing turns, 0 recorded backend errors; latest decoded
  turn 287 ms, 74,240 PCM samples, native heap ~177 MB.
- Process PSS 189 MB, system availability 802 MB; Android low-memory=false.
- Wake word detected at least once, but other recognition hypotheses were
  incorrect. This is evidence of working capture/inference, NOT ASR accuracy.
- All five attempted cloud tasks FAILED with zero dispatched Android actions;
  last exception was IllegalStateException at OpenAiClient#readSseText.
  Account quota exhaustion is a user-observed plausible cause, NOT proven by
  these diagnostic event types. Avoid unnecessary further cloud probes.
- Busy speech was discarded at least once.
- Voice mode was stopped when the passive report was generated.

No raw transcripts, audio, account details or secrets are reproduced here.

## Branch implementation after the device report

Branch: fix/hearing-offline-voice-20261012, based on feature/hearing-engine
2731cb8. Includes SSE failure category diagnostics (98ad772) and an opt-in
Lab voice local-only switch. The switch defaults OFF and, when ON, prevents
the voice foreground service's unsolicited model catalog query and blocks
unmatched voice commands before cloud planning. It also prevents the
MainActivity startup model catalog query when already enabled.

Exact local routing now covers general Settings and Internet/Bluetooth/
Display/Sound settings. Generic Settings uses Android ACTION_SETTINGS rather
than relying on launcher labels. These routes do not bypass OwnerGate or
local safety/confirmation checks. Uncertain/incorrect STT hypotheses are
not fuzzily rewritten into actions. Explicit text chat/sign-in can still
contact OpenAI; system STT fallback can independently use network.

## Verification and limitations

- Independent Kotlin host execution: 30/30 route/wake assertions PASS.
  All four compiled source/test files were restored from GitHub and their
  exact Git blob SHA-1 IDs checked against the branch before executing kotlinc.
  This is not a full repository checkout or Android build.
- Five OpenAI stream failure JVM cases PASS with two source/test files whose
  Git blob IDs also match the repository.
- GitHub static wiring review: 13/13 required source checks PASS.
- Prior Work-claimed APK build/tests apply ONLY to 2731cb8, not this branch.
- This branch has NOT been built into an APK, signed, installed or tested on
  the device. No GitHub Actions used. No stable branches changed.

## Next objective

When Android SDK/build execution is available, check branch HEAD and run
the focused Kotlin scripts, static integration validators, assembleLab and
lintLab. Check package io.jarvis.mobile.lab, owner-bound configuration,
signature and APK SHA-256; publish only a proven signed result.

On A52 after updating, re-enable JarvisAccessibilityService, check OwnerGate,
enable experimental local hearing, enable local-only voice, and (for a strict
offline audio trial) disable system STT fallback. Restart voice mode.

Use labelled wake, flashlight, STOP and Settings commands with real-world
speech; record technical counters and observed on-screen action evidence.
Measure memory, missed/incorrect commands, and resume after TTS. If unclear,
return to previous known owner-bound APK and disable the experimental switch.
