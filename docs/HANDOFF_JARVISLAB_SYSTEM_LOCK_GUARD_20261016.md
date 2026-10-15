# JarvisLab — Android system lock preflight, 2026-10-16

Working branch: `security/lab-os-lock-preflight-20261016` (based on `security/lab-sensitive-ui-wake-20261015` @ `0d41f09b4315510707adf25125759ef3aa74a355`).
Scope: defense-in-depth for future Jarvis Guardian. No UI/lockscreen replacement, no privileged Android APIs, no change to existing OwnerGate, CELL, signing or permissions.

## Confirmed code issue before change

`SensitiveUiActionPolicy` protected a known bank package and visible password-input nodes, but its Accessibility path did not query Android's actual device-locked/keyguard-showing state. A custom SystemUI PIN keypad may expose neither a recognized bank package nor a password field.

## Change

- `JarvisAccessibilityService.isSensitiveWindowActive()` now first consults `KeyguardManager.isDeviceLocked` and `isKeyguardLocked` through `DeviceLockActionPolicy`.
- Either true state, unknown service or query exception produces a fail-closed result. Accessiblity gestures, node-clicks, text, scroll, screen summary and model vision already consult this same gate. The guard runs at execution time as well as observation time.
- `ActionEngine` continues to allow independent non-UI operations, such as local flashlight or media controls; the guard does NOT replace Android's own PIN, password or biometrics.
- Touch entered by the human through Android's own UI is not intercepted by the application.

## Reproducible checks

- `bash scripts/test_device_lock_guard.sh`: pure Kotlin/JVM 9-state policy matrix.
- `python3 scripts/validate_device_lock_guard.py`: 7 source-wiring predicates (static only).
- Existing `bash scripts/test_sensitive_ui_guard.sh` and `python3 scripts/validate_sensitive_ui_guard.py` must remain PASS.
- In Codex with Android SDK: `./gradlew :app:assembleLab :app:lintLab` and security/voice regression tests, inspect output/signing. No GitHub Actions.
- Device Samsung A52 Android 14: verify default lock PIN/biometric STILL enabled, try dummy locked-screen Tap/Swipe/TypeText/SystemScreenshot commands and see DENY; manually unlock with Samsung PIN/biometric; verify normal non-sensitive actions work. Never use real banking login or secrets in tests.

## Design constraints

- No automatic PIN entry, voice-only unlock or bypass of system keyguard.
- No `setKeyguardDisabled`, root/MDM privileges, hidden telemetry or collection of secrets.
- Android system state is security authority; OwnerGate only authorizes Jarvis application context.
- Keep `main` untouched, CELL OFF/HOLD.
- `isKeyguardLocked` can be true for an occluded or swipe-only screen; intentionally fail closed while it is showing.
- An Accessibility check before a gesture does not make Android state transitions atomic. Device test and further runtime hardening are still needed.

## Status

CODE COMMIT REQUIRED / PURE JVM 9 CASES TESTED / STATIC STRUCTURE TO VERIFY / ANDROID BUILD NOT RUN / DEVICE NOT RUN.

Official Android reference: https://developer.android.com/reference/android/app/KeyguardManager
