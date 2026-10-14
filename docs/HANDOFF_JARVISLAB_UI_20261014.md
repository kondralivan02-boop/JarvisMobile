# JarvisLab UI handoff — 2026-10-14

Base: `feature/cell-current-lab-20261014`, `3e5aa67dee0eff1c94a4916858cf2cce39e8bb85`.
The older README/state/build handoffs reference other branches; the explicit user request selects this feature branch.

## Implemented source

- Dark main screen with a quiet, static orb above the conversation. Settings, diagnostics, model selection and identity hashes occupy a separate full-screen view, with Back navigation.
- Bounded, process-local presentation of recognized command, dispatched action and returned result. Existing AgentRuntime, CompletionVerifier and LocalActionEvidence remain the execution/evidence sources. The projection grants no permissions and never executes actions.
- Mic illumination: Android speech callbacks or the existing local Silero VAD probability. No RMS/energy shortcut and no simulated speech animation. The local engine emits changes only, clears speech activity before decoding and preserves capture/decoding cancellation.
- Orb illumination: matching TTS onStart; matching onDone/onError/onStop or explicit cancellation clears it. Queuing a reply is not treated as actual speaking.
- THINKING occurs in actual planner work; EXECUTING starts after the existing dispatch-time safety check. Local success requires STATE_CONFIRMED. Cloud action completion remains conservatively unverified; canonical preflight/parse/permission/rate-limit/budget failures render an error/block instead of success.
- Presentation mutations carry the cancellation epoch; starting a presentation validates the caller's lifecycle inside the mutation lock. STOP invalidates approvals and workers, cancels local audio, requests foreground-service STOP and removes gesture indicators. A rejected service stop clears pending UI flags and reports an unconfirmed stop. New chat also stops old audio before clearing the display.
- A tiny, nonfocusable, nontouchable Accessibility overlay shows the submitted tap coordinate or swipe endpoints only while the gesture is pending. It does not animate an invented touch path or confirm action success. Rejection/completion/cancellation/timeout/unbind/destruction/Stop remove it. Semantic node-clicks have no invented touch coordinates.
- OwnerGate, CELL integration/default OFF, confirmation policies, manifest permissions and GitHub workflows are unchanged. No Actions execution and no main merge.

## Verification evidence

Actual host runs:

- All 25 `scripts/validate_*.py` validators PASS; the camera validator also ran 61 JVM scenarios.
- Presentation reducer: 26 executed expectations PASS, including late work after Stop, wrong epoch, unverified dispatch, TTS completion, sticky action failure and planner error/block codes.
- AgentRuntime cancellation: 19/19 PASS; HearingEngine: 11/11 scenarios PASS; hearing capture: 24 checks PASS.
- Intent layer: 31/31 PASS; confirmation tickets: 35/35 PASS; observed camera tap gate: 7/7 PASS; conversation update: 14/14 PASS.
- CELL host integration: 12/12 PASS and CELL bridge: 11 scenarios PASS (host crypto, not Android Keystore runtime).
- TaskEvidenceLedger/CompletionVerifier, VoiceDiagnosticSession, VoiceTaskTrace, five OpenAI stream-failure cases and 30 offline routing checks PASS.
- Wake matching: 12 valid / 16 invalid / 8 window cases PASS; stop matching: 11 valid / 10 invalid PASS.
- Voice cancellation integration PASS; JVM: 9 stop phrases, 5 ordinary phrases, 5 cancellation scenarios PASS.
- Refresh lifecycle: 23 scenarios PASS. Original launcher failed because it pins absent Gradle-cache Kotlin 2.2.10 jars; the same test source and fixtures were executed with only the compiler classpath adapted to local Kotlin 2.3.20.
- `git diff --check` PASS.
- Local `:app:assembleLab :app:lintLab` succeeded. Final APK metadata, APK SHA-256 and exact committed BUILD_REF are recorded alongside the artifact after the commit build.

Known unrelated test failure: `scripts/test_local_stress.sh` references `ActionTrustPolicyV2.kt`, which is absent in the starting commit as well. The suite was actually attempted and failed compilation; it is not PASS. Real decoder/model-accuracy tests were not run.

## Build/device limits

GitHub read/write available. JDK 17, Kotlin compiler, Gradle 9.6 and Android SDK 37.0/build-tools 36.0.0 were prepared locally. Gradle used an untracked Windows init script to select the bundled Python executable for the unchanged model-preparation task, and local writable Android/Gradle homes. Model dependencies passed their pinned SHA-256 checks.

The current session has no owner-bound environment parameters, prior signing key or previous APK. The produced verification artifact is **enrollment-only**, locally debug-signed. It is not an owner-bound update and must not be offered as a compatible replacement for installed Lab. No fingerprints were copied from the screenshot, no dummy binding was inserted, and OwnerGate was not weakened.

ADB reports no attached devices. UI appearance, VAD/recognizer accuracy, audible TTS, indicator alignment over other apps, battery cost, process death and Samsung lifecycle behavior are NOT device-tested. The reference UI screenshot was inspected; prior mockups were not retrievable in the cached chat.

Back uses the platform OnBackInvokedDispatcher on API 33+; the old override remains solely for API 26–32. The lint suppression is limited to that migrated legacy override, not a baseline or global lint disable. Reference: https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture

## Required device pass with a correctly signed owner-bound APK

Enable JarvisAccessibilityService after the APK update. Keep the existing stable app and installed Lab data.

1. Verify OwnerGate AUTHORIZED and CELL OFF in the separate settings screen; close it with both the button and system Back.
2. In each STT backend, speak and pause: mic lights only during detected speech, then recognizing/thinking/executing follows real work.
3. Run a confirmed local flashlight action, an unavailable/blocked cloud request, and a gesture: verify the displayed evidence and that the point is noninteractive and at the submitted coordinates.
4. Listen to TTS, press Stop during TTS/capture/cloud work and begin a new chat. Audio and highlights stop; no late result replaces the stopped/new-chat state. Already-dispatched Android effects cannot be undone.
5. Confirm a non-shutter UI action, then change its target to a shutter before execution: the existing camera policy must still block capture without a separate photo-specific ticket.

Capture the build SHA, backend, visible state and diagnostic report on failure. Never describe these device gates as passed from host tests alone.
