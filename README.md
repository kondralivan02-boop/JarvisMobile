# Jarvis Mobile — personal Android/OpenAI assistant

Version: 0.3.0-dev

Jarvis Mobile is an independent Android assistant prototype. It is **not** the official ChatGPT app and must not be presented as an OpenAI product.

## Target device

Primary test device:

- Samsung Galaxy A52 / `SM-A525F`
- Android 14
- One UI 6.1
- 4 GB physical RAM
- RAM Plus disabled
- SELinux Enforcing / Samsung Knox present

## Implemented

- Native Kotlin Android app scaffold
- `Continue with ChatGPT` OAuth/PKCE flow scaffold
- Local encrypted OpenAI session storage using Android Keystore + AES-GCM
- OpenAI ID-token RSA/JWKS validation
- Account-specific model discovery
- Streaming Responses API client (`store=false`, `stream=true`)
- Android `AccessibilityService`
- Global Home / Back / Recents / Notifications / Quick Settings actions
- Tap and swipe gestures
- Click visible text and type into focused input
- Launch installed apps by human-readable app label
- Phone-number calling action
- Local contact-name lookup for calls (contact data stays on-device)
- Media play/pause, next/previous and media-volume actions
- Explicit two-step confirmation before calls
- Re-observe → one action → re-observe agent loop (max 6 steps)
- Android speech recognition and Android text-to-speech
- Agent action allow-list
- Personal-use owner gate
- Device binding combines Android-scoped ID with an EC key generated in Android Keystore
- Returning ChatGPT sign-in verifies the same validated account subject
- Refresh-token rotation is serialized before secure storage update
- Strict Responses API Structured Outputs (`json_schema`, `strict=true`) for Android action plans
- Notification listener: read active notifications only on explicit request, open a unique notification, dismiss only after confirmation
- Flashlight control through `CameraManager`
- Native alarm/timer actions through `AlarmClock`
- Calendar open/create flow through the system Calendar app without calendar read/write permission
- Native entry points for Internet, Bluetooth, display and sound settings
- Clipboard read only on explicit request; local clipboard write
- Source-level action-contract validation in CI (Action ↔ Engine ↔ parser ↔ strict schema)

## Personal anti-sharing design

The application has two security modes.

### Enrollment-only build

When `JARVIS_OWNER_DEVICE_SHA256` or `JARVIS_OWNER_ACCOUNT_SHA256` is not configured, the app can sign in and display:

- `DEVICE FP` — a SHA-256 fingerprint derived from the Android-scoped device identifier plus the installation’s Android Keystore public key
- `ACCOUNT FP` — a SHA-256 fingerprint derived from the validated OpenAI account subject

Android-control commands are blocked in this mode.

### Owner-locked build

After both fingerprints are configured in the private GitHub Actions Secrets, the app only enables its agent when both the device and the ChatGPT account match. Copying the APK to another phone or using another ChatGPT account therefore leaves the agent locked.

This is practical personal-use anti-sharing, not an absolute DRM guarantee against a determined attacker who can reverse-engineer and patch APK bytecode.

## Build target

- Android Gradle Plugin 9.4.1
- Gradle 9.6.0
- compileSdk 37
- minSdk 26
- targetSdk 37
- JDK 17+

## CI

GitHub Actions is configured for manual runs and version tags rather than every development commit. This avoids wasting runner attempts while the current GitHub runner is unavailable. A persistent private APK signing key still needs to be stored in GitHub Actions Secrets before the enrollment APK is installed, because enrollment and owner-locked updates must use the same signing identity.

## Next development block

- Foreground voice service / wake phrase
- Better UI and local conversation store
- File/document picker and safe URI handling
- Screen-capture/vision fallback when Accessibility tree is insufficient
- Persistent release signing through GitHub Actions Secrets
- First successful enrollment APK build and on-device test
