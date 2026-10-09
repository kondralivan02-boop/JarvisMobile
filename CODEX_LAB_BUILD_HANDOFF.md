# JarvisMobile: передача сборки Lab в Codex

**Исполнитель сборки:** исключительно Codex. **Репозиторий:** `kondralivan02-boop/JarvisMobile` (private).
**Ветка:** `integration/lab-pr1-pr4-20261009` (открытый Draft PR #5). Использовать именно актуальный HEAD ветки, записать полный SHA перед работой.
**Цель:** доказуемая компиляция и выдача Android APK `io.jarvis.mobile.lab`; не выдавать source/JVM PASS за проверенный Android build.

## Строгие ограничения

- Не запускать GitHub Actions, `workflow_dispatch`, CI runners или автосборку по тегам. Lab push-trigger отключён.
- Не сливать PR, не изменять `main`, `stabilize/first-apk` и `feature/runtime-self-test`.
- Не удалять старую Lab/стабильную APK, не изменять стабильные package IDs, OwnerGate, разрешения и политику подтверждения камеры.
- Не печатать и не коммитить владелецкие SHA, токены, refresh tokens, keystore, пароли или содержимое пользовательских запросов.
- Исправлять ошибки при необходимости только в интеграционной ветке, минимальными патчами и с повторными тестами. При неожиданном изменении HEAD сначала пересмотреть diff.
- Пока не завершены аппаратные испытания, не писать «на Samsung работает» или «съёмка безопасна».

## Алгоритм исполнения

1. `git fetch origin`; переключиться на указанную интеграционную ветку; обновить `--ff-only`; проверить `git status --short`, `git rev-parse HEAD`.
2. Проверить окружение: JDK 17, доступность `kotlinc`, Gradle wrapper 9.6, Android SDK platform 37 и build-tools с `apksigner` / `apkanalyzer`. Если что-либо недоступно, указать фактический blocker; ничего не выдавать за PASS.
3. Из корня репозитория выполнить с остановкой на любой ошибке:
   ```bash
   set -euo pipefail
   bash scripts/test_intent_layer_jvm.sh
   bash scripts/test_task_evidence_ledger.sh
   bash scripts/test_confirmation_ticket_gate.sh
   bash scripts/test_agent_runtime_cancellation.sh
   bash scripts/test_voice_task_trace.sh
   for validator in scripts/validate_*.py; do python3 "$validator"; done
   python3 scripts/test_refresh_lifecycle.py
   python3 scripts/test_voice_cancellation.py
   ```
   Записывать точные численные результаты и SKIP отдельно. `validate_camera_flow.py` может запускать собственный Kotlin-тест.
   **Обязательная новая регрессия:** остановка `STOP` сразу после `ConfirmationTicketGate.consume()` должна инвалидировать исходную эпоху подтверждённого действия. Проверить `ConfirmationTicketGateTest.kt` и оба статических валидатора `validate_confirmation_lifecycle.py`, `validate_lab_integration.py`; в UI и Voice запрещено переснимать `AgentCommandCancellation.snapshot()` после подтверждения.
   **Защита камеры при изменении UI:** `ActionEngine.execute()` повторно проверяет актуальную цель `Tap`/`ClickText`/`ClickViewId`. Если затвор обнаружен только в момент исполнения, действие без отдельного подтверждения должно завершиться блокировкой до нажатия. Выполнить `python3 scripts/validate_camera_flow.py` с JVM-сценариями `CameraSafetyPolicyJvmTest.kt`. Критическая регрессия: `ConfirmationTicketGate.Ticket.cameraCaptureAuthorized` выдаётся **только** когда пользователю запрошено `Подтвердить съёмку фотографии`. Билет обычного подтверждения никогда не должен позволять снимок после смены цели. Исполнитель `AgentRuntime.confirm()` передаёт `confirmationTicket.cameraCaptureAuthorized`, а не `true`; в UI и Voice при выдаче билета передаётся исходный `outcome.confirmationText`. Выполнить `bash scripts/test_confirmation_ticket_gate.sh` и проверить привязку билета в обоих каналах.
4. Получить **старую установленную Lab APK** (если доступна) и её сертификат. Для реального обновления требуется тот же signer certificate SHA-256. При наличии старой Lab выставить `JARVIS_LAB_PREVIOUS_APK` на локальный путь, чтобы сборочный скрипт проверил совместимость. При отсутствии старой APK **не заявлять совместимость обновления**. Ни в коем случае не удалять установленный Lab, чтобы обойти ошибку подписи.
5. Для APK, которая должна управлять телефоном, нужны корректные `JARVIS_LAB_OWNER_DEVICE_SHA256` и `JARVIS_LAB_OWNER_ACCOUNT_SHA256` в защищённом окружении Codex (не из GitHub/комментариев). Если их нет, собирать только enrollment-only и прямо указать, что Android-управление будет заблокировано до регистрации; не подставлять фиктивные значения.
6. Выполнить **в Codex**, не в Actions:
   ```bash
   bash scripts/build_lab.sh
   ```
   Скрипт должен выполнить контракты, `:app:assembleLab`, `apksigner verify --verbose --print-certs`, проверить `io.jarvis.mobile.lab` и создать `artifacts/lab/JarvisLab.apk` с `JarvisLab.sha256`.
7. Проверить фактическую подпись и сертификат, package ID, SHA-256 APK и вшитый `BUILD_REF`. Передать результат как скачиваемый артефакт Codex без публикации APK/ключей в публичный репозиторий.
8. Отчёт: `HEAD SHA`, список изменений, реальные команды и PASS/FAIL/SKIP, Android build PASS/FAIL, APK путь, SHA-256, signer certificate SHA-256, режим OwnerGate, результат сравнения со старой Lab APK, что не тестировалось на Samsung.

## Аппаратные release-gates после Codex

Проводятся пользователем на Samsung A52 Android 14 отдельно. Не объявлять их выполненными по сборочным тестам:
- фото **никогда не снимается до отдельного подтверждения затвора**; отрицательная команда «открой камеру, но не фотографируй»;
- подтверждение одноразовое, истекает через 2 минуты и отменяется при новом чате / новой команде / стопе;
- результат `RETURNED_UNVERIFIED` не произносится как `Готово`;
- `IntentClassifier` не падает на русском «привет»;
- проверить `ERROR_NO_MATCH(7)`, Accessibility `PASS`, голосовой стоп и локальные действия;
- сохранять обычную установленную APK `io.jarvis.mobile`.

**STOP:** при любом сбое компиляции, сертификата или OwnerGate не устанавливать APK автоматически и не подменять реальные результаты предположениями.
