# Jarvis Mobile — personal Android/OpenAI assistant

Version: 0.1.0

Jarvis Mobile is an independent Android assistant prototype. It is **not** the official ChatGPT app and must not be presented as an OpenAI product.

## Target device

Primary test device:

- Samsung Galaxy A52 / `SM-A525F`
- Android 14
- One UI 6.1
- 4 GB physical RAM
- RAM Plus disabled
- SELinux Enforcing / Samsung Knox present

## Implemented in v0.1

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
- Android speech recognition and Android text-to-speech
- Agent action allow-list
- Personal-use owner gate

## Personal anti-sharing design

The application has two security modes.

### Enrollment-only build

When `JARVIS_OWNER_DEVICE_SHA256` or `JARVIS_OWNER_ACCOUNT_SHA256` is not configured, the app can sign in and display:

- `DEVICE FP` — a SHA-256 fingerprint derived from the Android-scoped device identifier
- `ACCOUNT FP` — a SHA-256 fingerprint derived from the validated OpenAI account subject

Android-control commands are blocked in this mode.

### Owner-locked build

After both fingerprints are configured in the private repository build variables, the app only enables its agent when both the device and the ChatGPT account match. Copying the APK to another phone or using another ChatGPT account therefore leaves the agent locked.

This is practical personal-use anti-sharing, not an absolute DRM guarantee against a determined attacker who can reverse-engineer and patch APK bytecode.

## Build target

- Android Gradle Plugin 9.4.1
- Gradle 9.6.0
- compileSdk 37
- minSdk 26
- targetSdk 37
- JDK 17+

## CI

GitHub Actions currently builds an enrollment/debug APK and uploads it as the `JarvisMobile-enrollment` artifact. A persistent private signing key will be moved into GitHub Actions Secrets before the owner-locked release channel is enabled.

## Planned v0.2

- Serialize rotating refresh-token updates for concurrent requests
- Confirmation gate for irreversible/high-impact actions
- Contact-name lookup + call confirmation
- Multi-step observe → act → observe loop
- Media controls
- Notification reader/action layer
- Foreground voice service / wake phrase
- Better UI and local conversation store
- Screen-capture/vision fallback when Accessibility tree is insufficient
