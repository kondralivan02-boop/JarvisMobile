# Jarvis Lab — active product (historical JarvisMobile repository)

> **Product decision, 2026-10-18: Jarvis Lab is the ONLY active development product.**
> The old Jarvis Mobile app (`io.jarvis.mobile`) is **LEGACY / FROZEN**:
> no new features, routine fixes, release builds or device rollout unless the owner explicitly authorizes an exception.
> This is a product/documentation policy, **not a code deletion or an enforced GitHub protection**.

**Active package:** `io.jarvis.mobile.lab`. **Historical repository name:** `kondralivan02-boop/JarvisMobile`.
The current Lab build type and package ID remain unchanged; its implementation reuses shared sources
under `app/src/main` and inherits the `debug` build configuration. Do **not** delete these
sources, remove `debug`/`release`, rename the package, or uninstall either installed app.

**For Lab builds only:** `bash scripts/build_lab.sh` / `./gradlew :app:assembleLab`
after verifying the selected branch, SDK, owner-binding and signing. Never substitute
`assembleDebug` and claim it is a Lab APK. A documentation decision does not mean
that the current experimental branches are integrated or that a new APK was built.

**Agent entry point:** [AGENT_START_HERE.md](AGENT_START_HERE.md).
**Product direction:** [docs/JARVIS_LAB_PRODUCT_DIRECTION.md](docs/JARVIS_LAB_PRODUCT_DIRECTION.md).
The remaining README is preserved as a **historical Jarvis Mobile reference**; its
old version/build/CI statements are not current Jarvis Lab evidence.

## Historical Jarvis Mobile reference (unchanged content)

📘 **[Справочник на русском: возможности, команды, безопасность и диагностика](docs/USER_GUIDE_RU.md)**

> The Russian user guide reflects the tested 0.7.0-dev source snapshot; its verified/unverified distinctions take precedence over older roadmap text below.

Version: 0.7.0-dev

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
- Foreground voice mode with visible notification and wake phrase `Джарвис/Jarvis`
- Persistent account model selector shared by text and voice modes
- Encrypted local conversation history using Android Keystore
- Accessibility observations now include package, view ID, bounds and scrollability
- Semantic click/type by view ID and semantic scroll actions
- Password fields are redacted from observations and blocked from automatic typing
- Deterministic safety gate for risky universal UI clicks such as Send/Pay/Delete/Install
- SMS compose flow using local contact resolution; final Send click remains confirmation-gated
- Optional Android 14 MediaProjection screen-vision session with explicit user consent
- Vision image input is sent to Responses only when Accessibility is insufficient or a UI action failed
- Global lock-screen, power-dialog and system-screenshot actions
- Android Storage Access Framework file picker with no broad storage permission
- Text attachments are size-bounded and added as request context
- Image attachments are pre-sampled before decode, resized and JPEG-bounded for 4 GB RAM devices
- PDF attachments are rendered locally with Android `PdfRenderer` and sent as up to four page images
- Attachment contents are one-shot and are not persisted into encrypted conversation history
- Attachment contract validation runs before Android setup in CI
- Mobile chat layout with separate user/assistant/system message cards and auto-scroll
- Horizontally scrollable service controls sized for phone screens
- Bottom composer with file, microphone and send controls
- Local `Новый чат` clears conversation, pending confirmation and one-shot attachment without signing out
- Raw-coordinate safety inspection now includes the tapped node plus its ancestor chain
- UI contract validation runs before Android setup in CI
- Screen vision now keeps one Android 14 MediaProjection VirtualDisplay and resizes/rebinds its surface on display changes
- Voice mode prefers Android on-device speech recognition and falls back to the system recognizer if the local language is unavailable
- A running Voice mode can pick up a newly saved ChatGPT session without service restart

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

GitHub Actions is configured for manual runs and version tags rather than every development commit. A runner probe on 2026-10-03 still failed before any job step started, so Android compilation remains externally blocked rather than failing inside project code. A persistent private APK signing key still needs to be stored in GitHub Actions Secrets before the enrollment APK is installed, because enrollment and owner-locked updates must use the same signing identity.

## Next development block

- Dedicated low-power wake-word engine evaluation (current wake phrase uses Android SpeechRecognizer while Voice mode is active)
- Persistent release signing through GitHub Actions Secrets
- First successful enrollment APK build and on-device test
