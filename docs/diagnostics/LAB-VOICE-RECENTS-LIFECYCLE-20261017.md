# JarvisLab A52: swipe from Recents stops voice mode (2026-10-17)

## Confirmed report

Installed Android 14 (SDK 34) Lab APK source build:
`a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`.
User removes **the recent-app card by swiping**, NOT Settings > Force stop.
After removing the card, their voice-mode toggle becomes inactive. The report
from 11:56:55 has `Voice mode running=true` **after the app was opened**,
which does NOT prove the service survived the earlier swipe:
`MainActivity.onResume()` can reactivate hands-free when opted in.

Other observed facts: OwnerGate AUTHORIZED, microphone granted,
Accessibility/NotificationListener connected, first PCM at 395 ms with reused
prewarm, PSS 213 MB, system available 567 MB, CLOUD #15 duration 15,695 ms
with one unverified step, two BUSY voice events during that request.
Previous `p90` values in the installed APK are computed by a known buggy
small-sample index formula; the separate percentile fix is included in the
source ancestry of this branch but is NOT in the installed APK.
`AuthProtocolException @ OpenAiAuthManager#refresh` is a distinct cloud
auth problem; neither that exception nor `ERROR_NO_MATCH` proves a reason
for foreground service death.

## Verified platform and code

Android `Service.onTaskRemoved()` is called when its app's recent task is
removed while the service remains running, unless it was configured with
STOP_WITH_TASK. The manifest already omits `stopWithTask`, whose default is
false. The Android 14 foreground microphone restrictions still apply. The
existing `VoiceForegroundService` uses `START_NOT_STICKY`, explicitly
refuses null start Intents, starts only after visible UI/consent, and does not
stop on `MainActivity.onDestroy()`. No boot receiver or background mic
restart exists. The Samsung battery policy may restrict background work,
but that is not demonstrated by this particular log.

Official sources:
- https://developer.android.com/reference/android/app/Service#onTaskRemoved(android.content.Intent)
- https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.samsung.com/mobile/app-management.html

## Implementation: passive, Lab-only differentiation

- Explicit `android:stopWithTask="false"` in Lab manifest. Does not claim
  to change the original false-by-default behavior.
- `VoiceForegroundService.onTaskRemoved()` records a fixed marker with
  `wasRunning` and calls `super`. It does **not** call stopSelf, restart the
  service, reacquire the microphone or weaken OwnerGate/permissions.
- Other markers: `FOREGROUND_READY` only after foreground registration,
  `FOREGROUND_REJECTED`, `EXPLICIT_STOP`, and `SERVICE_DESTROYED`.
- `VoiceServiceLifecycleTrace` saves only bounded integer counters (0..9999)
  and a fixed event enum into private Lab SharedPreferences. Writes are
  synchronous because the process may be killed immediately after task removal.
  No timestamps, audio, transcripts, wake phrases, command text, identities,
  owner binding, token, stack trace or cloud content are recorded.
  Stable package variants neither write nor expose these markers.
- The passive self-test includes `Voice lifecycle history`. A missing
  `onTaskRemoved` or `onDestroy` callback is not evidence that nothing
  happened. Abrupt process kill and Android Task Manager Stop may skip callbacks.
- No `START_STICKY`, BOOT receiver, alarm-based retry or background
  microphone launch was added. User STOP remains authoritative.

## Device acceptance, once a separately compiled owner-bound Lab APK exists

1. **After installing**, re-enable JarvisAccessibilityService when needed,
   verify OwnerGate AUTHORIZED and RECORD_AUDIO; leave CELL OFF.
   Open Lab and enable hands-free. Check the visible foreground notification.
   Run diagnostics and record the lifecycle counters.
2. Swipe the Lab card away from Recents only. **Do not reopen Lab yet.**
   Wait 10-20 seconds. Record whether the *existing* microphone foreground
   notification persists, and try a harmless local wake command.
3. Reopen Lab. Compare counters: `recents_removed`,
   `recents_while_running`, `destroyed`, `explicit_stops`,
   `foreground_ready`, `foreground_rejected`. Interpret them together
   with the notification and response observed *before reopening*.
4. Test notification STOP separately: reopen Lab and verify hands-free
   remains OFF; never auto-revive a user-stopped service.
5. If swiping still kills the service, check Samsung Settings > Battery >
   Background usage limits > Never sleeping apps, and app Battery >
   Unrestricted when available. This may help, not guarantee survival,
   and will allow higher background battery use.
6. Device logcat (if ADB available) and ApplicationExitInfo may be needed
   for a system/OEM kill that bypasses lifecycle callbacks.

## Verification boundaries

Pure JVM counter test: 19 assertions PASS. Android-host SharedPreferences
stub test: 12 assertions PASS. Android Service, actual Samsung task-swipe,
full Gradle compile, instrumented tests, and battery impact: NOT RUN in
this session. This branch builds on the earlier unmerged percentile correction;
the already installed CG-04 owner-bound APK is unchanged.
