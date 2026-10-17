# JarvisLab A52: independent voice lifecycle review and passive capture probes

Date: 2026-10-17
Review input: user-supplied Claude independent architecture analysis.
Base verified on GitHub: `fix/lab-voice-rearm-after-speech-20261017`,
commit `cb2dc45a21764f2c51b6cf6f42229ba51e3b4b43`.
Changes in this branch are diagnostics only, isolated from CG-04 and stable.

## Current real device observation

On the Samsung Galaxy A52 Android 14, an already-running microphone foreground
service continued running after the Activity was swiped from Recents. The user
successfully said "Джарвис", commanded flashlight ON and verified the lamp.
A second wake failed until the Activity was reopened. A later wake and
flashlight OFF succeeded. The self-test reported `running=true`,
`OwnerGate=AUTHORIZED`, and the local task action as `STATE_CONFIRMED`.

These facts **do not** establish whether the second failure was TTS,
Android mic silencing, recorder stall or Android scheduler delay.

## Independent findings checked against actual source

1. **CONFIRMED DIAGNOSTIC GAP:** `running=true` is a service flag, not proof of
   fresh AudioRecord PCM. Before this change, Self-Test only reported the
   previous decoding turn's samples and one startup first-PCM timestamp.
2. **CONFIRMED DIAGNOSTIC GAP:** `listenNow()` could early-return because
   `recognitionActive` or `activeUtteranceId` without recording which guard
   prevented scheduling. A separate `scheduleListen()` guard likewise returns
   while speech is queued.
3. **CONFIRMED CONTROL LIMIT:** existing `speechWatchdog` checks twice for idle
   TTS after an initial five-second delay, but has no hard timeout if
   `tts.isSpeaking` permanently remains true. Don't force-stop legitimate
   long TTS on speculation. Test and design a bounded policy separately.
4. **SOURCE CONTRADICTS a literal interpretation of Claude H6:**
   `MainActivity.onResume()` updates status and calls
   `maybeStartHandsFreeVoice()`; that method returns without starting a new
   service if `VoiceForegroundService.serviceRunning=true`.
   There is no explicit `ensureListening()` invoked on a running service from
   `onResume()`. UI visibility effects remain a **hypothesis**.
5. **SOURCE REFINES Claude H1:** `HearingEngine` opens a fresh
   `AndroidPcmSource` for each bounded local capture turn, including ordinary
   unattended listening cycles. It is not established that the second capture
   was uniquely the first recorder created in background. Microphone
   suppression is testable, not proved.
6. **SOURCE REFINES Claude H5:** `HearingEngine` explicitly closes its source,
   releases the microphone owner and normally clears busy state in finally,
   including on common exceptions. It does not set
   `VoiceForegroundService.recognitionActive=true` for continuous local PCM.
   Loss of native worker completion remains a separate possible failure.
7. **Watchdog ID note:** previously, the watchdog passed the same dynamically
   read ID twice into `matchesActiveReply`. That does not bind a task identity
   by itself. However `speak()` removes the single watchdog Runnable before
   scheduling the new one, and the callbacks execute on the main Handler.
   A stale watchdog hijacking the next utterance is therefore **not proven**.

## Diagnostic-only instrumentation

- `CaptureHealthTrace`: process-memory-only counters: recorder sessions,
  state, number of positive/all-zero PCM reads, samples, time since latest
  read, per-session OS silencing status, cumulative silenced sessions, and
  native read error code. No audio buffers, peak amplitudes, transcript,
  commands, identifiers, secrets or persistent training export.
- `AndroidPcmSource` (Lab only) records capture lifecycle and checks
  `AudioRecord.getActiveRecordingConfiguration().isClientSilenced()` on
  Android 10+ at a bounded cadence. Lack of configuration is UNKNOWN, not
  "silenced=false". All-zero PCM on its own does NOT prove OS suppression.
- `RuntimeDiagnostics` adds a passive, process-local PCM row and a section
  in the extended journal. `pid` is transient, useful only to distinguish
  process restarts across reports; it is not an owner identifier.
- `VoiceTaskTrace` adds `LISTEN_DEFERRED` to distinguish suppressed listen
  callbacks: reason 1=recognizer active; 2=TTS active in listenNow;
  3=TTS active in scheduleListen; 4=pending TTS init speech. No retry or new
  service is added.
- The existing local-hearing first PCM callback now correctly updates the
  notification from "Подготавливаю..." to "Слушаю..." within the active epoch.

This instrumentation is disabled outside the Lab applicationId. It introduces
no new permissions, boot receivers, wake locks, START_STICKY or bypass of
OwnerGate, confirmation, ACTION_STOP or Android 14 microphone restrictions.

## Required checks before claiming READY

- Run `bash scripts/test_capture_health_trace_jvm.sh`.
- Run `python3 scripts/validate_lab_live_microphone.py` and original
  `python3 scripts/validate_voice_lifecycle.py`.
- Run existing voice and hearing validators, then Android `:app:assembleLab`
  and `:app:lintLab` in a prepared build environment. Keep owner-bound
  fingerprints in approved protected variables, never in git.
- No Android build or device behavior is validated by plain JVM/static tests.

## Device acceptance sequence

After a real signed Lab APK update, re-enable
`JarvisAccessibilityService`, confirm `OwnerGate AUTHORIZED` and foreground
notification. Without reopening the Activity between commands, after swiping
it from Recents attempt five alternating flashlight ON/OFF commands.

If another wake fails, **do not stop/restart voice mode** before collecting
the extended Self-Test. Open UI solely to collect the passive report if
needed and inspect `PCM capture diagnostics`, `LISTEN_DEFERRED`, `pid`
and `client_silenced`. Compare screen on vs locked runs. A positive
`client_silenced=true` is evidence of OS policy, whereas `zero_reads` alone
is not. Use device-side Logcat/ADB to corroborate if available.

Source policy reference: Android AudioRecordingConfiguration.isClientSilenced
(API 29+), Android Developers:
https://developer.android.com/reference/android/media/AudioRecordingConfiguration
