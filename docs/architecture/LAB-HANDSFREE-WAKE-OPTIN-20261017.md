# JarvisLab: opt-in hands-free wake from an already user-started foreground service

Status: isolated feature branch; Android build and Samsung A52 run NOT verified.

## Verified starting point

MainActivity had a manual «Голосовой режим» button calling `startForegroundService(ACTION_START)`. VoiceForegroundService already handles the wake name, a 10-second follow-up window, cloud/local routing through AgentRuntime, STOP, and a visible foreground microphone notification. Its service was START_NOT_STICKY and not a boot receiver. This change reuses that mechanism. It does not create a second cognitive controller, executor or recorder.

## Opt-in behavior

In the Lab-only Settings panel, the new preference «Без кнопки: слушать „Джарвис“ после открытия Lab» defaults to OFF. When enabled in a **visible** MainActivity, and RECORD_AUDIO is granted, the existing OwnerGate recognizes the saved owner, and no voice start/stop is in progress, the Activity uses the existing startVoiceMode() method to start the existing microphone foreground service. Enabling the option explicitly requests missing microphone permission via the existing runtime permission flow. On later MainActivity.onResume events, a persisted opt-in may start the service again only while the Activity is foreground, not from a receiver or detached background worker. When the app window is closed, the existing service can continue, subject to Android lifecycle and policy, with its notification visible.

Turning off the setting stops the service. Pressing «Остановить голос» or the notification «Остановить» disables the saved opt-in, so foreground resume cannot silently re-enable the microphone. An explicit STOP or a newly stopped service is not automatically restarted. Null service Intents fail closed: they never start the microphone. Foreground-start exceptions are caught and the service stops instead of retrying from background.

The opt-in is not authentication or permission: each actual Android action retains the existing AgentOrchestrator, OwnerGate, AndroidOperationAuthority, confirmation and device-result verification checks. Lab-only branches use no new manifest permissions. Stable application code is gated so the opt-in behavior is Lab-only.

## Limits and tests

- After force-stop, boot or Android microphone foreground-service termination, hands-free wake is **not guaranteed** until the user opens Lab again. This respects Android 14 restrictions rather than silently starting a microphone service in the background.
- This is UX/lifecycle readiness, **not a new low-power DSP wake model**. Continuous local ASR may consume substantial battery and RAM. No claims about low battery drain until A52 measurement. Native model warmup/fallback availability and wake accuracy also require device testing.
- A spoken wake phrase is not a biometric owner identity, and no new permissions or bypasses are introduced.
- No new CG-03/CELL/NeuroVoice execution wiring has been enabled.

Host checks: `bash scripts/test_lab_handsfree_optin_jvm.sh` runs **15 policy JVM assertions**: default OFF, Lab-only, foreground-only, mic permission, OwnerGate readiness, single service start, STOP priority, post-kill foreground recovery, and persistence of opt-out. Static source review separately verifies UI/service wiring and fail-closed START. Kotlin host tests do **not** compile the Android Activity/Service, measure consumption, or prove Samsung behavior. `assembleLab`, device tests, and APK publication remain required before enablement on a real phone.

## Device acceptance sequence (after actual Lab build only)

1. Confirm `JarvisAccessibilityService` re-enabled after the APK update and OwnerGate AUTHORIZED. In Settings, opt in to hands-free (explicit `RECORD_AUDIO` permission). Verify the foreground microphone notification appears.
2. Leave Lab/Home and lock the screen. Say «Джарвис», then a harmless local command; observe actual response. Test silence/no-wake; note recognition misses and battery/memory over at least 30-60 minutes.
3. Use notification «Остановить». Reopen Lab: microphone MUST stay off and opt-in MUST be unchecked. Disable microphone permission and verify no auto-start.
4. Force-stop Lab or reboot. Verify no illegal background microphone restart; re-open Lab and validate opt-in/owner/permission gates. Record device OS background restrictions separately, not as PASS from host JVM.

## Official Android platform rule checked

- Android developers, *Restrictions on starting a foreground service from the background*: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- Android developers, *Foreground service types: Microphone*: https://developer.android.com/develop/background-work/services/fgs/service-types

Android 14+ enforces while-in-use `RECORD_AUDIO` for a microphone foreground service. Ordinary background creation and `BOOT_COMPLETED` microphone FGS launch are restricted; starting from a visibly resumed Activity after explicit opt-in avoids inventing an Android background-service exemption. A foreground service that was legitimately started while visible may continue as the Activity goes to the background, subject to OS lifecycle, resource limits and user controls. **Decision:** no boot receiver, no sticky microphone restart, no broad permission workaround; an optional assistant-role implementation would need separate design and review.
