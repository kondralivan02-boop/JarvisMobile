# JarvisLab: background wake readiness, opt-in recovery (2026-10-17)

**Scope:** Lab-only lifecycle improvement to the EXISTING `VoiceForegroundService`. This is **not** a new always-running agent, a permission grant, a hidden microphone process or a complete battery-optimized wake-word engine. No production/stable behavior change is intended. This change is isolated from working Lab, CELL and NeuroVoice integration branches.

## Verified code behavior before change

- `MainActivity.startVoiceMode()` already starts `VoiceForegroundService` from a visible Activity via `startForegroundService` after `RECORD_AUDIO` permission check.
- The service already has a visible ongoing microphone foreground notification and routes a detected wake-name/command through existing voice recognition, `AgentRuntime.executeLocal` and `AgentRuntime.plan`. STOP/cancellation, OwnerGate, operation confirmation and native `ActionEngine` remain the existing gates.
- Every `onStartCommand` returned `START_NOT_STICKY`, so there was no opt-in sticky recovery of that service after the OS killed its process.
- `onCreate` could trigger `loadModelIfPossible()` before any wake command in Lab cloud-enabled voice mode. This is an unsolicited network/model-catalog preparation, not needed for hearing the wake name. The first command already uses `loadModelBlocking` lazily when required.

## New behavior

- A **Lab-only** settings toggle, OFF by default, permits best-effort `START_STICKY` recovery after the user *first* starts the foreground voice mode from the visible activity. Preference alone does not start the microphone. An `armed` bit is stored after a successful explicit foreground start. Null-Intent system restart is rejected unless Lab, opt-in and prior arming all hold.
- Explicit voice-mode STOP revokes `armed`, stops the foreground service and releases recognition resources. Verbal STOP still cancels a task without closing the user-requested wake listener.
- Settings changes signal the running service to update its restart mode. A cancel delivered to an already-stopped service immediately stops that newly-created service instead of leaving an idle service instance. Pending `ACTION_SPEAK` or active command cancellation no longer accidentally downgrade an opted-in running Lab session to `START_NOT_STICKY`.
- Lab voice service no longer fetches the OpenAI model catalogue on creation, *before* hearing a command. Text UI/model-selector behavior is outside scope. The existing cloud planning path remains available *after* a confirmed wake + command; local-only setting still blocks cloud voice tasks.
- Foreground microphone notification, Android 14 permissions, wake parser, owner/confirmation gates, single Android native executor and STOP logic remain. No BOOT_COMPLETED receiver, scheduler, new Accessibility permission, stealth capture, hidden telemetry or alternate OS executor.

## Testing

```bash
bash scripts/test_lab_wake_standby_jvm.sh
python3 scripts/validate_lab_wake_standby.py
bash scripts/build_lab.sh           # requires configured Android SDK / native assets / owner-bound signing
```

Kotlin/JVM lifecycle policy test: 17 assertions. Source contract validator: 20 static checks. Static checks are not Android runtime tests. Build and Samsung Galaxy A52 checks are required separately.

## Limitations, device acceptance

- `START_STICKY` **requests** Android to recover a previously running service after an OS process kill. It does not guarantee immediate restoration, survive force-stop, bypass Android's FGS limits or automatically start a microphone FGS after reboot. Android 14+ forbids starting a microphone FGS directly from BOOT_COMPLETED in ordinary apps.
- No quantitative reduction in battery, PSS, CPU or wake false-positive rate has been measured. Existing speech recognition and optional local neural VAD/ASR can be costly, and fallback recognizers may use network despite an offline preference. Actual low-power always-on wake-word spotting is a separate architecture/device benchmarking task.
- Audio is only captured in a visibly running foreground microphone service after the user starts it. Spoken wake text is a hypothesis, **not owner authentication**; high-impact actions still need existing confirmation. Do not infer real action success from speech or planner return text.
- A52 test: enable permission and `JarvisAccessibilityService` first, turn ON recovery in Lab Settings, press 'Голосовой режим' ONCE while UI is visible, then leave the app. Confirm ongoing service notification, test wake-only → command, wake+command, STOP cancellation while listener remains, and notification/manual voice-mode STOP disarms recovery. Test OS process kill without force-stop separately and record whether restart happened, microphone indicator, battery/CPU/PSS. After reboot, no automatic microphone start is expected. Measure long-idle drain with/without service and rollback by switching recovery OFF.

Official Android reference: `Service.START_STICKY` and the Android foreground service microphone/while-in-use restrictions on developer.android.com.
