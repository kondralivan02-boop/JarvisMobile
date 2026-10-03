# JarvisMobile — полный handoff для Codex / ChatGPT Work

Дата контрольной точки: 2026-10-03

## 0. Начинать отсюда

Репозиторий: `kondralivan02-boop/JarvisMobile`

Рабочая ветка: `stabilize/first-apk`

Базовый HEAD перед созданием этого handoff: `c7031681d85e6524de0881cc42e038be1c4b95af`

НЕ начинать разработку с `main`. Текущая инженерная работа идёт в `stabilize/first-apk`.

Первая цель не «добавить ещё функций», а получить первый реально собирающийся, устанавливаемый и запускаемый APK.

---

## 1. Цель проекта

JarvisMobile — самостоятельное Android-приложение для Samsung Galaxy A52 SM-A525F / Android 14.

Архитектура:

```text
Voice/Text
   ↓
OpenAI model
   ↓
structured Android action
   ↓
local Android Action Engine
   ↓
public Android API / Accessibility / optional screen vision
   ↓
observe → decide → act → observe
```

Большая модель локально на телефоне не запускается. «Мозг» остаётся облачным OpenAI, а телефон содержит локального агента, безопасность, память, голос, Android-действия и интерфейс.

Приложение не должно выдавать себя за официальный клиент OpenAI и не должно использовать поддельный официальный брендинг.

---

## 2. Устройство-цель

Проверенный целевой профиль:

- Samsung Galaxy A52
- model: SM-A525F
- Android 14
- One UI 6.1
- RAM: 4 GB
- RAM Plus: OFF
- firmware/baseband: A525FXXSCFYF1
- build: UP1A.231005.007.A525FXXSCFYF1
- CSC: SER/SER,SER/SER
- SELinux enforcing
- Knox 3.10
- Knox API 37
- HDM 2.0-7

Проект должен оставаться экономным по RAM и батарее.

---

## 3. Текущая версия

Полное приложение:

```text
versionCode = 7
versionName = 0.7.0-dev
namespace/applicationId = io.jarvis.mobile
minSdk = 26
targetSdk = 37
compileSdk = 37
```

Bootstrap:

```text
module = :bootstrap
applicationId = io.jarvis.mobile.bootstrap
purpose = доказать toolchain / SDK / APK pipeline до компиляции полного агента
```

---

## 4. Критическое правило разработки

До первого установленного и запущенного APK:

**НЕ ДОБАВЛЯТЬ НОВЫЕ PRODUCT FEATURES.**

Разрешены только:

- build/toolchain fixes;
- compile fixes;
- manifest/resource fixes;
- crash fixes;
- smoke-test fixes;
- test/contract fixes;
- CI/reproducibility fixes;
- документация текущего состояния.

Причина: до этой ветки функциональность росла быстрее, чем подтверждалась реальной Android-сборкой.

---

## 5. Первый APK — точный порядок

1. Проверить Gradle wrapper и checksum.
2. Собрать `:bootstrap:assembleDebug`.
3. Получить `bootstrap/build/outputs/apk/debug/bootstrap-debug.apk`.
4. Установить его на SM-A525F.
5. Проверить, что приложение запускается и открывает Android Settings / Accessibility.
6. Только после этого запускать full-app contract checks.
7. Собрать `:app:assembleDebug`.
8. Исправлять реальные ошибки Android compiler/logcat.
9. Установить full enrollment APK.
10. Проверить:
   - запуск;
   - ChatGPT sign-in;
   - загрузку списка моделей;
   - текстовый ответ модели;
   - voice smoke test;
   - Android actions должны оставаться disabled в enrollment build.
11. Затем owner-lock и поэтапное включение Android-действий.

Основной документ: `FIRST_APK.md`.

---

## 6. Текущий build stack

Root plugin:

```text
com.android.application = 9.4.1
```

Toolchain:

```text
Gradle = 9.6.0
JDK = 17
compileSdk = 37
Build Tools = 36.0.0
Platform Tools = installed by CI/devcontainer
```

AGP 9 использует built-in Kotlin, поэтому отдельный `org.jetbrains.kotlin.android` plugin намеренно не добавлен.

Восстановлен отсутствовавший:

```text
gradle/wrapper/gradle-wrapper.jar
```

Wrapper JAR SHA-256:

```text
497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7
```

Gradle 9.6.0 bin distribution SHA-256:

```text
bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01
```

Не менять версии вслепую. Сначала использовать текущий стек и получить реальную ошибку компиляции.

---

## 7. Почему APK ещё нет

GitHub Actions job создаётся, но завершается до выполнения первого шага.

Наблюдалось:

```text
job exists
steps = null
conclusion = failure
```

То есть не выполнялись даже:

- checkout;
- Python contract tests;
- JDK setup;
- Android SDK setup;
- Gradle;
- исходный код.

Следовательно, эти падения не являются ошибками Kotlin/Gradle проекта.

Точный billing/quota endpoint текущему GitHub connector недоступен. Ранее в другом проекте аккаунт уже достигал included Actions minutes, поэтому quota/billing остаётся сильным кандидатом, но не утверждать точную причину без UI/API подтверждения.

Push-trigger для development commits выключен, чтобы не плодить пустые failure runs.

---

## 8. Независимый build path

В репозитории есть:

```text
.devcontainer/devcontainer.json
.devcontainer/setup-android.sh
scripts/build_bootstrap_local.sh
```

Предназначение: GitHub Codespaces / совместимая devcontainer-среда.

Setup:

- JDK 17
- Android command-line tools 15859902
- Android API 37
- Build Tools 36.0.0
- Platform Tools

Android command-line tools SHA-256:

```text
4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583
```

Команда:

```bash
bash scripts/build_bootstrap_local.sh
```

Текущий ChatGPT GitHub connector не умеет создавать Codespace самостоятельно.

Локальная container-среда этого чата не смогла скачать Android SDK из-за сетевых ограничений.

---

## 9. Bootstrap module

Создан минимальный `:bootstrap`, чтобы отделить toolchain-проблемы от сложности полного агента.

Он:

- Java-only;
- не зависит от OpenAI;
- не зависит от Accessibility service;
- не зависит от MediaProjection;
- не зависит от Kotlin-сложностей полного app;
- показывает `Jarvis Bootstrap`;
- выводит Android/device;
- умеет открыть Android Settings;
- умеет открыть Accessibility Settings.

Если bootstrap не собирается — сначала чинить toolchain, не full app.

---

## 10. CI pipeline

Файл:

```text
.github/workflows/android-build.yml
```

Порядок:

1. checkout
2. build doctor
3. JDK 17
4. Android SDK
5. API 37 / Build Tools
6. Gradle wrapper verification
7. bootstrap assembleDebug
8. bootstrap checksum
9. bootstrap artifact upload
10. full-app contracts
11. full `:app:assembleDebug`
12. full APK checksum/upload

Важно: full app больше НЕ имеет `continue-on-error: true`.

Если full compile ломается, run должен честно быть красным, при этом bootstrap artifact уже успевает быть загружен.

---

## 11. Build Doctor / contracts

Скрипты:

```text
scripts/validate_build_doctor.py
scripts/validate_action_contract.py
scripts/validate_security_contract.py
scripts/validate_attachment_contract.py
scripts/validate_ui_contract.py
```

Последняя ручная сверка:

```text
Action classes = 42
parser action types = 42
strict schema action types = 42
missing engine handlers = 0
missing schema variants = 0
extra schema variants = 0
```

Security checks: PASS.

Attachment checks: PASS.

UI checks: PASS.

Build doctor logical checks: PASS.

Это статическая проверка, а НЕ доказательство Android compilation.

---

## 12. Уже найденные стабилизационные ошибки

После перехода в build-first были исправлены:

### Gradle wrapper missing

В repo были `gradlew` и properties, но отсутствовал `gradle-wrapper.jar`.

Исправлено официальным Gradle 9.6 wrapper JAR с verified SHA.

### ContactResolver Kotlin/Java interop

Неверно использовался Java nested class `ContactsContract.CommonDataKinds.Phone` как Kotlin object.

Исправлено на прямые static member references:

```text
Phone.CONTENT_URI
Phone.DISPLAY_NAME
Phone.NUMBER
Phone.IS_PRIMARY
```

### Voice two-phase wake flow

Сценарий:

```text
"Джарвис"
→ "Слушаю"
→ следующая команда без повторного "Джарвис"
```

теперь поддерживается через command window.

Timeout/NO_MATCH сбрасывает pending command window.

### MediaProjection

Для display changes используется существующий VirtualDisplay:

```text
resize(...)
setSurface(...)
```

Не создавать второй VirtualDisplay в той же Android 14 MediaProjection session.

### Security test drift

Security contract раньше ожидал старую строку `display.surface = ...`, хотя код был переведён на `setSurface(...)`.

Тест исправлен.

### Enrollment smoke test

Раньше enrollment mode блокировал вообще весь model request через `requireAuthorized`.

Теперь разделено:

```text
requireAssistantAccess(session)
canExecuteAndroidActions(session)
```

Enrollment build:

- может проверить ChatGPT text/voice;
- НЕ может выполнять Android actions.

Locked owner build:

- может выполнять Android actions только при device/account match.

---

## 13. Текущая Android agent architecture

Основные классы:

```text
MainActivity.kt
accessibility/JarvisAccessibilityService.kt
agent/Action.kt
agent/ActionEngine.kt
agent/AgentOrchestrator.kt
agent/ActionSafetyPolicy.kt
voice/VoiceController.kt
voice/VoiceForegroundService.kt
vision/ScreenCaptureService.kt
notifications/JarvisNotificationListenerService.kt
contacts/ContactResolver.kt
files/AttachmentReader.kt
storage/ConversationStore.kt
storage/TokenVault.kt
security/OwnerGate.kt
security/DeviceIdentity.kt
openai/*
```

Action preference:

1. public Android API
2. Accessibility semantic view-id/text
3. semantic scroll
4. optional screen vision
5. raw coordinates only last fallback

Loop:

```text
observe → decide → one action → observe → continue
```

Agent max steps = 6.

---

## 14. Current action surface

42 action variants currently exist.

Categories include:

- open app
- home/back/recents
- notifications
- notification read/open/dismiss
- quick settings
- lock screen
- power dialog
- system screenshot
- system settings panels
- tap/swipe
- click/type by text
- click/type by view ID
- scroll
- clipboard
- volume
- flashlight
- alarm/timer
- calendar/event
- media controls
- SMS compose
- call contact/number

Do not add more until first APK.

---

## 15. Accessibility safety

Accessibility observations include:

- package
- view ID
- text
- content description
- bounds
- clickable
- editable
- scrollable

Password nodes:

```text
text = [REDACTED]
desc = [REDACTED]
```

Automatic typing into password node is blocked.

Raw coordinate target safety inspects tapped node plus ancestor chain.

---

## 16. Safety gate

High-impact actions must be enforced locally, not only by model prompt.

Currently confirmation includes:

- calls;
- dismiss notification;
- risky generic clicks;
- raw tap if target chain looks risky.

Risk terms include Send/Pay/Delete/Install/Purchase/Transfer/etc and Russian equivalents.

Future SMS send/payment/delete/install actions must remain locally gated.

---

## 17. Notifications privacy

NotificationListener exists.

Notification content must not be continuously sent to OpenAI.

Only use notification content when user explicitly requests notification-related work.

Dismiss notification requires confirmation.

---

## 18. Screen vision

Optional MediaProjection foreground service.

User must grant Android system screen-capture consent.

Android 14 rule: a new MediaProjection session requires new consent.

Within one active session:

- create one VirtualDisplay;
- resize/rebind surface on display changes;
- capture frame only on demand.

Vision fallback is used only if:

- Accessibility tree is too poor; or
- previous UI action failed.

Image is not continuously streamed to OpenAI.

---

## 19. Voice mode

Foreground microphone service exists.

Wake phrase:

```text
Джарвис / Jarvis
```

Prefers Android on-device SpeechRecognizer when available.

Falls back to system recognizer if local language unavailable.

If service starts before OpenAI login, it can reload newly saved session later.

This is NOT yet a dedicated low-power wake-word engine. Do not add one until first APK milestone passes.

No speaker identity/voiceprint recognition currently exists.

---

## 20. Conversation memory

`ConversationStore`:

- Android Keystore AES/GCM;
- max 40 messages;
- max text length 8000/message;
- history passed to model in bounded amount.

Attachments are one-shot.

Large attachment contents/Base64 are NOT persisted into conversation history.

---

## 21. File handling

Uses Android Storage Access Framework:

```text
ACTION_OPEN_DOCUMENT
```

No broad storage permission.

Supported:

- text
- image
- PDF

Bounds:

- text max 768 KB
- image pre-decode sampling
- max image payload 6 MB
- PDF max 4 rendered pages
- PDF total rendered payload max 8 MB
- Responses max attachment images = 4

PDF is rendered locally via Android `PdfRenderer`.

---

## 22. OpenAI architecture

Important: re-check current official OpenAI documentation before changing auth endpoints/scopes because product APIs can change.

Current code implements browser OAuth/PKCE + loopback callback + token vault + JWKS validation.

Current code references:

```text
https://auth.openai.com/api/accounts/authorize
https://auth.openai.com/api/accounts/oauth/token
https://auth.openai.com/.well-known/jwks.json
https://api.openai.com/v1/models
https://api.openai.com/v1/responses
```

Current requested scope includes:

```text
openid
profile
email
offline_access
resource.invoke
chatgpt.tokens.use.direct
```

Security properties already implemented:

- PKCE
- state
- nonce
- RS256/JWKS validation
- issuer
- audience
- exp/nbf
- returning account subject must match
- returning client ID must match
- synchronized refresh
- refresh-token rotation persisted

Do not embed API keys in APK.

Do not scrape private ChatGPT endpoints/cookies.

---

## 23. Model list / Responses caveats

`OpenAiClient.listModels` currently expects auth-specific model response shape using fields such as:

```text
models
visibility
slug
display_name
```

Needs real-device/API validation.

Responses uses strict JSON schema action plan.

Known area to test carefully:

`readSseText` behavior on real stream lifecycle.

If API response shape differs, fix based on actual HTTP response and current official docs, not guesses.

---

## 24. Owner binding / anti-sharing

Goal: copied APK should be unusable for Android control by another account/device.

Current fingerprints:

- ChatGPT/OpenAI account subject hash
- device combined fingerprint
- Android Keystore EC public-key fingerprint
- ANDROID_ID is included in combined device fingerprint

Device key:

- AndroidKeyStore
- EC secp256r1
- SHA256withECDSA challenge signing supported

Modes:

```text
ENROLLMENT_ONLY
LOCKED
```

Enrollment mode does not execute Android actions.

Locked mode requires both account and device fingerprints.

Pure local protection is defense-in-depth, not unbreakable DRM.

Future strongest form: remote signed entitlement/challenge.

---

## 25. Signing incident — IMPORTANT

During earlier development, a generated signing JKS/base64/password was briefly committed and then removed by rebuilding branch history.

Treat that key as COMPROMISED FOREVER.

Never reuse it.

A brand-new persistent signing key is required before the first real owner enrollment/update chain.

Signing key requirements:

- never commit to repository;
- store in GitHub Actions Secrets or another secure secret store;
- enrollment APK and owner-locked update must use the same signing identity;
- otherwise Android cannot update normally;
- uninstall/app-data reset can destroy Keystore device identity and change owner fingerprint.

No current valid persistent release signing key is stored in repo.

---

## 26. Enrollment flow

Planned flow:

1. Build/install enrollment APK with persistent signing identity.
2. User signs into ChatGPT/OpenAI.
3. App displays safe hashes:
   - device fingerprint
   - account fingerprint
4. Approved hashes configured as secrets:
   - `JARVIS_OWNER_DEVICE_SHA256`
   - `JARVIS_OWNER_ACCOUNT_SHA256`
5. Build owner-locked APK.
6. Install as update over enrollment APK so app data/Keystore identity remain.
7. Test Android actions.

Do not uninstall between enrollment and locked update unless intentionally re-enrolling device.

---

## 27. Manifest / permissions

Current manifest includes permissions for:

- INTERNET
- foreground services
- microphone foreground service
- media projection foreground service
- RECORD_AUDIO
- CAMERA
- MODIFY_AUDIO_SETTINGS
- CALL_PHONE
- READ_CONTACTS
- POST_NOTIFICATIONS
- SET_ALARM

Long-term UX preference: sensitive permissions should be requested just-in-time rather than all at startup.

This cleanup is known but must not delay first APK compilation unless it is a runtime blocker.

---

## 28. Known unverified areas

Not yet proven by real Android build/device:

- full Kotlin/Android compile;
- OpenAI OAuth lifecycle in real browser on SM-A525F;
- loopback callback reliability on Android;
- current OpenAI `/v1/models` response shape;
- Responses SSE lifecycle;
- structured output compatibility for selected account models;
- foreground microphone behavior on Samsung Android 14;
- MediaProjection orientation/device behavior;
- accessibility behavior in third-party apps;
- notification listener permission/runtime;
- contact/call permissions;
- full attachment pipeline;
- signing/update chain.

Treat all of these as test targets, not completed facts.

---

## 29. Commercial direction

Longer term the app may become a paid/commercial product.

Therefore:

- do not copy source code from unrelated OSS apps;
- use references/architecture ideas only when license-compatible;
- maintain independent implementation;
- consider Play Store Accessibility policy;
- privacy policy/consent will be required;
- keep architecture modular.

Commercial work is NOT current milestone.

Current milestone remains first APK.

---

## 30. Collaboration / execution rules

When continuing this project:

1. Never claim work happened unless a real tool action happened.
2. Never pretend background work.
3. Distinguish:
   - verified fact
   - hypothesis
   - plan
4. After user says `го`, execute available work immediately.
5. If an error occurs:
   - admit it;
   - identify cause;
   - fix it;
   - verify the fix.
6. Prefer atomic Git commits for multi-file changes:
   - blob
   - tree
   - commit
   - update ref
7. Do not make broad speculative rewrites before compiler/device evidence.
8. Keep `main` intact while stabilizing.
9. Work from `stabilize/first-apk`.
10. Do not add features before first APK install/launch.
11. GitHub repository is the source of truth, not chat memory.
12. Important decisions/status changes should be written into repository docs.

---

## 31. What to do next

Immediate next task:

### Path A — if GitHub runner works

Run Android CI manually.

Expected sequence:

```text
Build Doctor
→ bootstrap assembleDebug
→ bootstrap artifact
→ full contracts
→ full app assembleDebug
```

If bootstrap builds:

- download APK;
- install on SM-A525F;
- confirm launch;
- then inspect full app compile result.

If full app compile fails:

- use actual compiler errors;
- fix smallest set;
- re-run.

### Path B — Codespaces

Create Codespace for `stabilize/first-apk`.

Let devcontainer run setup.

Then:

```bash
bash scripts/build_bootstrap_local.sh
```

If bootstrap succeeds:

```bash
./gradlew --no-daemon --stacktrace :app:assembleDebug
```

Do not resume feature development until at least bootstrap APK has been installed and launched.

---

## 32. Source-of-truth rule

If this document conflicts with the actual code:

1. actual current branch code wins for implementation details;
2. FIRST_APK.md wins for current milestone;
3. this document explains intent/history;
4. verify changing external APIs from official current documentation.



## Post-handoff stabilization

Current working HEAD at this update: `765d16d90d307aa360a221299bd0650c9c61f809`.

Additional verified fixes after the original handoff:

- exact OAuth loopback callback path enforcement;
- JVM loopback smoke test passed;
- explicit enrollment action refusal text;
- owner re-authorization for confirmed Android actions;
- persisted voice-session reload before authorization;
- Build Doctor manifest-component checks;
- local bootstrap path runs Build Doctor first;
- fresh GitHub Actions probe `37151529021` still failed before any step with no artifacts.


---

## 33. Build continuation — 2026-10-04

This section supersedes older build-status statements where they conflict.

- Prior Work session installed verified Android command-line tools 15859902, Platform 37.0, Build Tools 36.0.0 and Platform Tools.
- Full Temurin JDK 17.0.20.1 with working `javac` was verified.
- A real `:bootstrap:assembleDebug` reached bootstrap Android resource-processing tasks and exited 1; the final error line was lost with the temporary environment and must be reproduced.
- SDK package-name mismatch was confirmed: use `platforms;android-37.0` while keeping `compileSdk = 37` / `targetSdk = 37`.
- SDK package/path fix committed as `2eafef732fb40315e7e33cbdff31662c9dbd63a7`.
- Persistent local Gradle failure logging committed as `99b71e90b55f18ea1c1dfecdd4447b8f4f21ad95`; next local run writes `build-logs/bootstrap-last.log`.
- GitHub Actions runner issue remains separate: latest known run `37151529021` failed before Checkout.
- No successful bootstrap APK or device install is claimed yet.


---

## 34. Bootstrap build hardening after Work handoff

Current build-preparation changes after the recovered Work status:

- `7a05763384fd69444d5c5c12cde9146b0bb26876` — full JDK 17 compiler preflight, stronger transient SDK-download retries, CI Gradle-log artifact;
- `37d9c59e4d3c32dde943554e01f94f8a1abac047` — post-assemble bootstrap APK verifier using official Android SDK tools `apksigner` and `apkanalyzer`;
- `f2c8acbedfccb5807686925838a0492520c0ddca` — Java runtime 17 verification and explicit CI pipefail for truthful Gradle exit status.

The verifier rejects a produced bootstrap APK if its signature fails, application ID/version/SDK contract changes, permissions appear, services/providers appear, or the single MainActivity contract is broken.

No new GitHub Actions run was created by these branch commits because branch push runs remain disabled. No successful APK or device install is claimed.
