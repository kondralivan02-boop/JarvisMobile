# Voice recovery after TTS initialization failure

Date: 2026-10-17. Repository: `kondralivan02-boop/JarvisMobile`.
Base: `fix/lab-voice-rearm-after-speech-20261017`,
`cb2dc45a21764f2c51b6cf6f42229ba51e3b4b43`.
Work branch: `fix/lab-tts-init-failure-recovery-20261017`.

## Confirmed source path

In `VoiceForegroundService.kt`, `onInit(ERROR)` clears `pendingSpeech` and
requests recognition. A subsequent `speak()` calls `stopListening()` and,
because `ttsReady` is false, queues `pendingSpeech`. Initialization has already
failed, so no successful initialization is pending to drain that reply.
`scheduleListen()` rejects requests while `pendingSpeech != null`.
This is a source-confirmed dead-end, not a captured Samsung failure sequence.

Record terminal initialization failure. Later replies keep their existing
notification update and resume recognition instead of queueing speech that
cannot be drained. Replies during pending initialization remain queued.
STOP guards, action authority, OwnerGate and service-start behavior are unchanged.

## Actual verification

- Clean checkout and exact base SHA confirmed before creating the work branch.
- Remote branches and all 12 open PRs inspected; existing TTS terminal-callback
  repair at the base is preserved, without combining other development branches.
- Regression source contracts added before production changes:
  `python -X utf8 scripts/validate_voice_lifecycle.py` failed with the two new
  initialization-failure assertions. The same command passed after the fix.
- All 32 `scripts/validate_*.py` executed using bundled Python with UTF-8:
  29 PASS, 2 FAIL, 1 blocked by missing executable.
- `validate_ui_contract.py` FAIL: foreground/dictation ownership and pending
  voice-start timeout assertions. `validate_agent_truthfulness.py` FAIL:
  failure-state precedence assertion. Both failures reproduced using the
  validators and source files read directly from the unchanged base commit.
  They are separate unresolved baseline findings; neither validator was weakened.
- `validate_build_doctor.py` could not execute `bash -n`: Bash unavailable.
- `scripts/test_voice_cancellation.py`: static integration PASS; JVM SKIPPED
  because `kotlinc` is unavailable. Camera validator also explicitly skipped JVM.
- Independent reviewer: no actionable finding; voice lifecycle validator and
  `git diff --check` PASS. Review is source-only.

## Build blocker and handoff

GitHub read YES; repository API reports push permission YES. Local Git checkout
YES. Python source checks YES. Kotlin/JVM tests NO. Android build NO.
Device access NO (ADB and a connected device session unavailable).

Actual attempt: `gradlew.bat :app:assembleLab --no-daemon`.
Initial execution failed creating the default Gradle lock directory.
Retry with workspace Gradle cache started downloading Gradle 9.6.0, then was
stopped after toolchain inspection: installed Java is JRE `1.8.0_401`, not the
required JDK 17+, and Android SDK is not configured. No Gradle compilation ran,
no APK was produced, no signing or update compatibility was verified.
No Actions runs, device actions or changes to old APKs/secrets were performed.

Next: in a prepared JDK/Android SDK environment, run the existing Lab build
entrypoint and this source regression. Keep the baseline validator failures
visible. Add Android callback-level verification for TTS init failure followed
by repeated wake requests before claiming device recovery. This commit alone
is not an installable update or proof of runtime success.
