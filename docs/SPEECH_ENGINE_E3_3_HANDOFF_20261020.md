# E3.3 — isolated Android diagnostic entry

Base: `feature/lab-speech-tts-release-adapter-20261020`,
`5b16a188d6749e1aa452b9fe0f1dfbf27fee124a`. E3.2 contract:
`lab-research/speech-engine/kotlin/E3_2_LAB_ADAPTER.md`.

## Scope and admission

The existing Lab settings **Диагностика** menu now opens a non-exported
`SpeechDiagnosticActivity`, compiled only into Lab. **Включить эксперимент**
reserves the app audio session, without starting capture; **Запустить один цикл**
runs the real `LabSpeechCycleAdapter` with existing HearingEngine/ASR and an
advisory diagnostic echo responder. There is no command router or Android action
dispatch. Recognized words are shown only on the screen, capped at 2,000 chars;
echo input is capped at 1,000 chars. No audio/transcript file, upload or history.
No enabled preference or Activity transcript state is saved. Each new instance
is OFF, including recreation/process restart. Legacy voice remains the default.

`LabAudioOwnership` is a process-local audio interlock, not an authority system
or another speech coordinator. Only exact package `io.jarvis.mobile.lab` opts in.
Legacy VoiceController/VoiceForegroundService keep lifetime leases; the idle UI
controller explicitly retires before navigation. Old STT callbacks and matching
TTS onDone/onStop must finish before retirement can unlock the experiment.
On service destruction the existing native-turn worker witness is also required.
Cancel(), stop(), shutdown(), TTS onError and timers do not fabricate release.
During experimental ownership, legacy admission/listen/speak and hands-free start
are rejected; queued retries cannot bypass that guard. The diagnostic never
forcibly cancels an active legacy owner to obtain a lease. Return to the old UI
does not automatically restart capture; normal explicit legacy use can reacquire
ownership after experimental CLOSED.

Hands-free auto-start suppression lives only in the process, not a MainActivity
instance: recreating that Activity cannot undo the diagnostic handoff. A later
explicit legacy voice start clears it. Process restart preserves the original
legacy opt-in policy but never enables the experimental session.

Registry limits: 64 clients, 16 utterance IDs/client. Overflow or ambiguous
overlapping system recognizer requests disables experimental admission for the
process, without disabling legacy operation. Missing platform terminal callbacks
can likewise leave the experiment blocked. Finish old audio or manually restart
the app process; do not infer quiescence from silence. Unrelated apps/hardware
are governed by Android, not this in-process registry.

## Lifecycle and release

SpeechDiagnosticSession wraps consent/lifecycle; SpeechCoordinator remains the
single phase owner. Every explicit start/STOP/disable invalidates prior run IDs;
stale transcripts cannot speak or populate another run. Pause/window-focus loss,
permission revocation, app/platform microphone mute and Activity destruction
disable and close; returning/granting/unmuting never restarts the engine.
RECORD_AUDIO is rechecked before native source start. An enabled, foreground-only
single 250-ms scheduled check covers changes not delivered through the app's mute
preference or public platform mute broadcast. No privileged permission listener,
new permission, worker join on UI, background service or restart receiver.

ASR cancellation still waits for the existing native-turn worker witness, not
its early cancelled result. TTS cancellation still waits for the exact utterance
onStop/onDone (or a proven never-submitted request). An engine omitting those
callbacks remains STOPPING; no timed fake release. AudioFocus is handled by the
existing TTS driver, including denied focus and stale loss callbacks. The app
does not claim acoustic silence/echo-tail measurement.

STOP is available by button throughout loading/listening/processing/TTS. A
recognized STOP ends diagnostic processing before echo submission. Half duplex
means spoken STOP is **not heard during model loading or TTS**: use the button.
Every completed cycle stays idle until a new explicit start; there is no wake
loop or automatic rearm. Leaving the screen clears its transcript and detaches
the Activity observer; late release callbacks still retire the lease.
STOP while already IDLE stays IDLE: before the first start there is no native
task/coordinator callback to wait for. A regression covers this and STOP after
natural completion, so neither strands the UI in a fabricated STOPPING state.

The ASR backend takes an existing unclaimed warmup slot on its worker when
available. MainActivity cannot prewarm another decoder while the experiment
holds ownership. Native inference/model loading and teardown remain off main.
No changes to sherpa-onnx 1.12.14, Silero 5.1, RU Zipformer small INT8 weights,
licenses or lock hashes. TTS is the installed offline-marked Russian system
voice, not a new bundled neural voice. Provider metadata is not a network audit.

## Safety and compatibility

OwnerGate, AgentRuntime, ActionEngine, AndroidOperationAuthority, CELL, existing
permissions and model lock are unchanged. Shared UI/voice edits are exact-Lab
conditional; the non-Lab VoiceController path is also executed by host tests.
The source base already uses Lab LOCAL_APP authorization, not the old owner-bound
LOCKED build. E3.3 does not change that policy or insert owner hashes. Existing
APK files and the permanent signing key must be preserved.

## Verification commands

```bash
bash scripts/test_lab_audio_ownership.sh
bash lab-research/speech-engine/kotlin/run-tests.sh
bash lab-research/speech-engine/kotlin/run-hearing-probe.sh
bash scripts/test_speech_playback_host.sh
python3 scripts/validate_speech_diagnostic_entry.py
python3 -m unittest discover -s lab-research/speech-engine/tests -v
python3 scripts/test_voice_cancellation.py
bash scripts/test_speech_turn_recovery_jvm.sh
bash scripts/test_hearing_engine.sh
bash scripts/test_hearing_warmup.sh
bash scripts/test_voice_task_trace.sh
bash scripts/test_voice_wake_phrase.sh
bash scripts/test_voice_local_only.sh
python3 scripts/test_lab_privacy_accessibility.py
git diff --check
# Also run the 16 static contracts listed in scripts/build_lab.sh.
# From clean committed tree, prepared JDK17 / SDK37, pinned assets:
JARVIS_BUILD_REF="$(git rev-parse HEAD)" ./gradlew :app:assembleLab :app:lintLab \
  --console=plain --no-daemon -Pkotlin.compiler.execution.strategy=in-process
```

Initial host compilation exposed a nullable platform argument missing from the
TTS test fake; the fake now models the Android signature. Privacy source checks
remain intact with separate additional Lab guards. Startup validation had a
pre-existing stale assertion `canExecuteAndroidActions(current)` although the
base source checks `session`; it now checks the actual prewarm guard and its
ordering before model loading. No authority code was changed for these checks.
JVM/fake Android tests do not prove Android runtime, model accuracy or latency.
PowerShell runners are kept source-compatible but not executed on this Linux host.

## A52 device gate — NOT RUN in cloud

1. Keep the previous signed Lab APK. Check package/certificate/version before an
   update, install without uninstalling or clearing data. Re-enable
   **JarvisAccessibilityService** after the update for subsequent action-dependent
   tests. The diagnostic itself sends no actions; do not interpret it as an
   OwnerGate/action execution test.
2. First launch with experiment OFF: check ordinary Jarvis behavior. Finish
   dictation/TTS and explicitly stop legacy voice mode. If it is busy, opening
   the diagnostic must refuse rather than seize audio.
3. Settings → Диагностика → Speech Engine E3.3 → allow microphone if needed →
   Включить эксперимент → Запустить один цикл. Say an ordinary short phrase.
   Expect transcript, local diagnostic echo, IDLE; no Android action and no
   new listening. Russian offline system TTS must be installed already.
4. Repeat with button STOP during model loading, listening and playback; repeat
   rapid STOP/start, background/lock, rotation, mute and permission revocation.
   Returning/unmuting/granting must remain OFF until explicit enable/start.
   STOPPING must not unlock audio until matching native/TTS witness. Spoken STOP
   applies only while listening. Check process restart is OFF.
5. After diagnostic OFF/CLOSED, manually start the old voice mode. Check no
   concurrent capture or TTS, stale callback, action dispatch or saved transcript.

Record actual device outcomes before closing E3.3. Android callback behavior,
model startup/latency, focus interactions with other apps, Samsung lifecycle,
memory/CPU/battery and audible echo remain unverified until that device session.
