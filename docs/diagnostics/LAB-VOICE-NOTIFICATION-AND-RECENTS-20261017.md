# JarvisLab local hearing foreground notification, Android 14 A52

Date: 2026-10-17. Source branch: `fix/lab-task-latency-percentiles-20261017`; original VoiceForegroundService blob: `e7c47a22c8c1aa18681626a6de5c2e102172c0f3`. Isolated patch branch: `fix/lab-local-hearing-notification-20261017`.

## Reported device evidence

On A52 Android 14 / SDK34, installed owner-bound build `a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`, passive self-test at 11:56:55 showed `Voice mode running=true`, `tap_to_listening_ms=395`, `first_pcm_ms=395`, local hearing `turns=916 errors=0`. Voice timeline included `WAKE_ONLY`, `WAKE_WINDOW`, `TASK_STARTED`, and later `MODEL_RETURNED`. Screenshot notification still said `Jarvis Mobile · Voice mode / Подготавливаю локальный слух: русский`.

These facts prove an active foreground service **at the time of the self-test**, not survival after an earlier or later swipe from Android recents. The source `listenNow()` updates the notification to Preparing at each local STT start. The first PCM callback only updated `RuntimePresentation.listening()` and never updated the notification. The notification therefore could remain stale despite an active microphone and accepted tasks.

## Change

- In Lab only, the existing first-PCM callback, after its already present `running && !shuttingDown && hearingEpoch == epoch` guard, now updates the foreground notification to `Слушаю «<wake name>»` or the STOP-aware variant during execution. This is UI only, not a new recorder, permission, authorization, task, or retry loop.
- Extract the status text into tiny pure Kotlin `VoiceListeningNotification`; the existing system SpeechRecognizer readiness callback uses the same formatter, preserving the old wording.
- Correct the Lab notification title from the misleading `Jarvis Mobile` to `Jarvis Lab`, leaving the stable title unchanged.
- Do **not** change `START_NOT_STICKY`, the stop action, user consent, microphone foreground service policy, process recovery, or any CG/CELL module. A separate lifecycle-diagnostics branch already exists and must be reviewed rather than duplicated.
- New host test `bash scripts/test_voice_listening_notification_jvm.sh` (8 JVM assertions) is added to `scripts/build_lab.sh` for the next Codex build. This does NOT compile the Android service; Android build and A52 testing remain required.

## Android task removal distinction

Normal swipe of an Activity card from recents is different from pressing Android's **Stop** action for an active foreground app or doing Settings → Force stop. `VoiceForegroundService` is a started microphone foreground service with `START_NOT_STICKY`, and its UI Activity's `onDestroy()` does not stop it. Android/OEM may still terminate its process. Neither a stale notification label nor a reopened application's current `running=true` proves a service survived a swipe.

**Minimal conclusive device test (without reopening Lab):**

1. Launch installed Lab, verify OwnerGate AUTHORIZED and Accessibility connected. Enable explicitly opted-in hands-free, wait until first PCM and visible microphone indicator.
2. Press Home and say the wake name followed by a harmless flashlight command; record whether it works.
3. Swipe just JarvisLab's **app card** out of Recents. Do NOT tap foreground service Stop, Android active-app Stop, or Settings force-stop. Before reopening JarvisLab, check whether the foreground notification and microphone privacy indicator remain.
4. Without reopening Lab, say the same wake-and-command sequence. Note whether the result occurs and whether the notification disappears.
5. If the foreground service dies, capture ADB `dumpsys activity services io.jarvis.mobile.lab` or the app exit reason and compare with the existing lifecycle-diagnostics branch, rather than blindly turning on service auto-restarts.

Official platform sources:
- https://developer.android.com/reference/android/app/Service
- https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping

Other observations in this report (`AuthProtocolException` during OpenAI token refresh, `BUSY` drops, PSS 213 MB, system available 567 MB) are independent follow-ups and are not fixed by a notification status change.

## Evidence and limits

Host Kotlin 1.9 / JDK21 compiled the exact helper and test (verified matching Git blob IDs) with **8/8 PASS**. GitHub commit and file hashes must be checked separately. Full Android Gradle build, signing, A52 tests and release distribution are NOT RUN for this patch. Old installed APK remains unchanged.
