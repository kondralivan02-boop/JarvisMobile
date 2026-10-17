# JarvisLab: rearm voice after background TTS stop (A52, 2026-10-17)

## Device evidence and scope

Source: owner-provided 2026-10-17 Samsung A52 / Android 14 observations
from the existing owner-bound CG-04 APK (build
`a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`).

- Owner first enabled foreground voice mode inside JarvisLab, swiped the Activity
  from Recents, then successfully woke Jarvis and switched the flashlight ON.
- After that successful local command, subsequent "Джарвис" wake attempts were
  unresponsive until the Activity was opened again. After leaving the UI and
  repeating the experiment, flashlight OFF also worked.
- Earlier screenshot showed the ongoing "Jarvis Mobile · Voice mode" notification,
  while a self-test reported `running=true`, `WAKE_WINDOW`, `ROUTE_LOCAL` and
  `STATE_CONFIRMED`. The presence of the notification by itself does NOT prove
  the capture loop is receiving frames at the instant the owner speaks.

The source had `TextToSpeech.onDone` and `onError` paths that cleared
`activeUtteranceId` and rearmed listening, but `onStop` only cleared the visual
TTS indicator. If a speech utterance is interrupted by Android, the stale
`activeUtteranceId` prevents `listenNow()` from starting new capture.
This is a **confirmed code-path bug** and a plausible explanation of the
one-command-then-deaf device report; the actual Android TTS callback sequence
was NOT captured, so the precise device-side root cause remains unverified.

## Minimal isolated repair

- Preserve the existing local/cloud action routing, OwnerGate, Android
  permissions, confirmation, voice STOP and foreground-service lifecycle.
- A single `finishActiveReply` callback, guarded by current utterance identity,
  `running`, and `!shuttingDown`, clears the stale TTS state on `onDone`,
  `onError` and `onStop`, reopens a valid wake follow-up window and resumes
  recognition in the existing running Service.
- A **bounded passive watchdog** runs only after `TextToSpeech.speak` accepted
  a reply. After 5 seconds, it checks `tts.isSpeaking`; it needs two consecutive
  non-speaking probes spaced 2 seconds apart before recovering. Any positive
  speaking probe resets the idle count. While TTS is speaking, it NEVER starts
  simultaneous ASR. Once recovered, it drops the previous utterance identity,
  stops stale TTS and requests recognition exactly once. It does NOT replay
  commands, create a new Service or retry a native Android action.
- Explicit notification/UI STOP and voice STOP invalidate the watchdog; late
  TTS callbacks for superseded replies are ignored. This does not bypass
  Android's force-stop or microphone FGS launch restrictions.
- New bounded privacy-safe diagnostic events: `TTS_STOPPED_REARMED` and
  `TTS_WATCHDOG_REARMED`. No audio, transcripts, IDs or credentials stored.
- **No changes to AndroidManifest, START_NOT_STICKY, boot receivers,
  Accessibility, OwnerGate, CELL, NeuroVoice, existing working APK, or CG-04.**

## Verification and remaining risks

- `bash scripts/test_speech_turn_recovery_jvm.sh` executes 16 actual
  Kotlin/JVM assertions against the new policy. The host environment has Kotlin
  and Java, but does not have an Android SDK/Gradle/ADB or phone access.
- `scripts/validate_voice_lifecycle.py` is strengthened to verify guarded
  `onStop`/watchdog rearm and preserve the original monotonic wake-window,
  cancellation and FGS contracts. It must be run by a prepared Codex builder
  along with the full existing validator suites and `:app:assembleLab`.
- An Android build, owner-bound APK, signed update and real Samsung recurrence
  test remain **NOT RUN** in this session. A TTS implementation which falsely
  reports `isSpeaking=true` forever cannot be safely treated as idle.
- The previous one-command-then-deaf report is evidence of user-visible
  behavior. Do not claim it is fixed on the device before a controlled test.

## Device acceptance test after a real APK build

Before testing on A52, re-enable `JarvisAccessibilityService` after the APK
update and confirm OwnerGate AUTHORIZED. Explicitly start hands-free while Lab
is visible. Confirm foreground notification. Swipe the Activity from Recents.

For five consecutive cycles without reopening the Activity, say "Джарвис",
wait for "Слушаю", and alternate harmless local "включи фонарик" /
"выключи фонарик". Observe that voice wake and verified flashlight state still
work on EACH subsequent attempt, not just the first. Check that the
notification STOP action disables hearing, no rearm happens after STOP, and
the Self-Test reports new TTS recovery events only if they occurred. Never
attempt to auto-restart after Android Force Stop.

If the issue recurs, capture the process-local extended passive journal
immediately after reopening without manually toggling voice mode, and compare
`WAKE_ONLY`, `STT_RESULT`, `TTS_STOPPED_REARMED`,
`TTS_WATCHDOG_REARMED` and actual `running` state. An empty trace is not
proof that no frames were captured; native capture may have stalled.
