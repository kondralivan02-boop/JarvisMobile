# CELL-05.8 — подтверждённый CLOUD action через штатный localResult

Дата: 12.10.2026. Исходная ветка `research/cell-codex-bridge-20261012` @ `7946fe9a346b086624f01486b64309c273645d3a`.

## Повод
В [общем issue #19](https://github.com/kondralivan02-boop/JarvisMobile/issues/19#issuecomment-6125176229) Jarvis-команда обнаружила корректный пограничный случай: исходная облачная задача имеет `TaskEvidenceLedger.Route.CLOUD`, после запроса пользовательского подтверждения переходит в `WAITING_CONFIRMATION`. Подтверждённое действие после `AgentRuntime.confirm(...)` записывается через `TaskEvidenceLedger.localResult(taskId, pending, result)`. Первоначальный `LabEvidenceReceiptPort.recordLocal` мог бы провести действие через ledger, но не создать историческое событие из-за ожидания `Route.LOCAL`. Использование `recordActionResult` в этом месте ломало бы семантику терминального статуса.

Фактически проверена соответствующая цепочка в оригинальном `VoiceForegroundService.kt` GitHub, строки около 438–512 и 667–795, и базовая реализация `TaskEvidenceLedger`.

## РЕАЛИЗОВАНО (исследовательская ветка, без Android app)
- Добавлен явный `AcceptedReceiptBridge.recordConfirmedCloudLocalResult(...)`. Под общим монитором исходного ledger делается ровно **один** штатный вызов `TaskEvidenceLedger.localResult`, при этом память помечает событие `RouteKind.CLOUD`. Событие публикуется только если `before.route == CLOUD`, `before.status == WAITING_CONFIRMATION`, `before.hadConfirmation`, и число принятых receipts действительно увеличилось на 1. Терминальный статус полностью определяет сам штатный ledger.
- Добавлен `LabEvidenceReceiptPort.recordConfirmedCloudLocalResult(taskId, action, result)` с прежними fail-off правилами: при OFF, ошибке feature-flag или clock исполнение безусловно передаётся исходному `localResult`.
- **Старые** `recordLocal` и `recordCloudAction` не меняют своей семантики и продолжают отклонять несовпадающие маршруты.
- Добавлено 13 адресных тестов в `tests/ConfirmedCloudFollowUpJvmTest.kt`: CLOUD confirmation, no double count, old strict route behavior, отсутствующее ожидание, неправильный маршрут, CANCELLED, отсутствующий ID, OFF, ошибочная feature flag и clock, unsupported action, обычный нетерминальный cloud step, гонка отмены (48 итераций). Добавлены в `test_host.sh` с проверкой по исходным Jarvis классам при будущем запуске в полном checkout.

## ПРОВЕРЕНО

Сверены в GitHub исходные интерфейсы и точки вызова. На локальной Kotlin CLI среде (без Android SDK и полного Jarvis checkout) собраны **точные опубликованные Git blob версии изменённых** `AcceptedReceiptBridge.kt` и `LabEvidenceReceiptPort.kt`, `JarvisReceiptMapper.kt` и исходный Journal. Для зависимостей `Action/LocalActionEvidence/VoiceTaskTrace/TaskEvidenceLedger` применялась **упрощённая тестовая модель**, не реальные GitHub blob-классы.

Результаты локальных JVM-smoke тестов:
- **5/5 PASS** для новой cloud-confirmation ветки (принятая команда CLOUD/terminal receipt; CLOUD без pending; отмена; OFF; нетерминальное обычное cloud действие);
- **13/13 PASS** прежних сценариев `LabEvidencePortJvmTest` против той же тестовой модели;
- по Git blob SHA проверено совпадение локально собранного текста `AcceptedReceiptBridge.kt` и `LabEvidenceReceiptPort.kt` с опубликованными в GitHub: `02f47723b6103115651e339d1d67f05cc3879c1b` и `e405367221fefb722fd6e52199a7882ff38bd8db`.

**Новые 13 тестов на точных оригинальных классах Jarvis в этом этапе не выполнялись**, а только опубликованы и включены в host runner; без полного checkout их результат `NOT RUN`. Не выдавать локальные 5+13 на тестовой модели за реальные pinned JVM tests предыдущих CELL этапов.

## СОБРАНО / НЕ ПРОВЕРЕНО

Собран только локальный Kotlin/JVM тестовый JAR с исследовательскими адаптерами и моделями Jarvis API. **Android APK не собиралась.** Не проверены настоящая Gradle Android compile, AndroidKeyStore, OFF на реальном Android, A52, безопасность пользовательского подтверждения на устройстве, все CANCEL/STOP гонки реальной службы.

## Для Codex / Jarvis

Во время будущей отдельной Lab-only интеграции необходимо различать два типа вызовов `localResult`:
- для обычной `LOCAL` задачи: `port.recordLocal(...)`;
- для ожидавшей подтверждения `CLOUD` задачи на исходном `VoiceForegroundService` call site: `port.recordConfirmedCloudLocalResult(...)` с сохранением **ровно одного** штатного `localResult` (не `recordActionResult`).

Выбор ветки не должен давать памяти права на подтверждение, разрешение команд или изменение маршрута. Право на исполнение остаётся за исходными `OwnerGate` / `ConfirmationTicketGate` / cancellation. Никакого обращения к тексту речи или аргументам; только SET_FLASHLIGHT/SET_VOLUME. История OFF по умолчанию, только Lab. Никаких изменений `app/`, merge, Actions.

Следующая проверка: запустить `bash cell-research/android-memory/test_host.sh` в полном checkout на зафиксированной базе Jarvis, затем реальную compile-only Lab через Codex; результаты вернуть в issue #19.
