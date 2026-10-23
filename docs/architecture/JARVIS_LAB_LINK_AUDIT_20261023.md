# Jarvis Lab — фактическая карта адресных связей и разрывов (23.10.2026)

**Назначение:** технический срез связей ЕДИНОГО Jarvis перед любым расширением функций.
**Принцип:** [JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md](JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md).
**Проверенный исходный срез:** `feature/lab-cg05-runtime-integration-20261023` @ `b4151154a3d7b531e6ca635a03dbb49729839fd8`.
**Достоверность:** INSPECTED (прочитан исходный код и документы); JVM/Android/DEVICE не запускались в ходе составления карты.
**Область:** уже существующие интерфейсы; не создавать отдельные AI-агенты, executor, event bus, тяжёлые фоновые процессы или словарь фраз.

## 1. Реальные связи, без подмены гипотез исполнением

| Направление сигнала | Фактический путь и подтверждение в исходниках | Статус и граница |
|---|---|---|
| Hearing / распознавание → обработка обращения | `hearing/HearingEngine.kt`; `voice/VoiceForegroundService.kt` вызывает `AgentRuntime.matchLocal`, `executeLocal`, `plan` | **LIVE** — путь речи/команды есть. Это ещё не вызов `CognitiveAttentionGate` из живого голосового цикла. |
| Адресный сигнал → внимание | `cognitive/CognitiveAttentionGate.kt` → `IsolatedCognitiveCycle.kt` | **ISOLATED**, детерминированный метаданный gate; `CANCEL` — advisory, не нативный STOP. Отдельного рабочего подключения к Hearing/Voice не подтверждено. |
| Команда → модельная гипотеза | `AgentRuntime.matchLocal` → `LocalBrainShadowObserver.observe` → `LocalBrainFeature.enqueue` → `LocalBrainModel.infer` | **SHADOW / opt-in**, ограниченная модель. Модельная гипотеза не выбирает маршрут `AgentRuntime.matchLocal`. |
| Модель → когнитивная гипотеза | `LocalBrainGoalAdapter.inspect/inspectHandoffReadOnly` → `GoalReasoningCore.propose` → `CognitiveStepHandoff.inspectReadOnly` | **READ-ONLY**. Привязка по известным случаям volume/torch; заявленные метки наблюдения не являются аттестацией. Нет разрешения на Android-выполнение. |
| Структурированное значение → задача/владелец | `TaskContext.Meaning` → `CognitiveMeaningSnapshotBridge`, `TaskContinuityBridge`, `TaskOwnedReasoningGate` | **ISOLATED**. Meaning в текущем коде хранит `downSteps` и ограниченные поля; универсальное, без потерь, преобразование произвольного смысла в цель не доказано. Несколько identity разных контуров согласуются только в проверяемых сценариях. |
| Цель → Android-план → одно действие | `CognitiveRuntimeFeature.match/create` → нативный `CognitiveAndroidVolumeObservation` → `GoalReasoningCore`/`CognitiveStepHandoff` → `CognitivePlanSource` → `AgentOrchestrator.run(stepSource)` → `ActionEngine` | **LAB OPT-IN** (флаг сборки + переключатель процесса), только `громкость N процентов`; нативные authority/confirmation/STOP остаются в существующем исполнителе. Не выдавать host-код за проверку устройства. |
| Исполнение → наблюдение → следующая попытка | `AgentOrchestrator` записывает `TaskEvidenceLedger.recordActionResult`; `CognitiveRuntimeFeature.next` повторно читает Android volume при следующей итерации | **ЧАСТИЧНО LIVE** в узком Lab-пути; используется повторное реальное наблюдение, а не произвольная модельная строка. Универсальная goal-verification для Android отсутствует. |
| Ledger/world → общая когнитивная обратная связь | `CognitiveEvidenceReview.inspect` → `GoalReasoningCore.propose`; `IsolatedCognitiveCycle` соединяет её с attention/owned reasoning | **ISOLATED / READ-ONLY**. Synthetic `World` и caller-label `DEVICE_ADAPTER` не подтверждают устройство; `GOAL_OBSERVED_CANDIDATE` не финальное исполнение. |
| CELL → контекст | `cell/CellSettings.kt` → `LabCellMemory`/`CellStore`, выключена по умолчанию | **EXPERIMENTAL**. Не подаёт разрешения или команду в живой `AgentRuntime`. Самостоятельный глобальный проект CELL шире интеграции в Jarvis; не смешивать их масштабы. |
| Weight Lab → активные веса Jarvis | `LocalBrainFeature` использует отдельный lab model-int8 asset; Weight Lab в отдельной исследовательской ветке | **НЕ ОБЪЕДИНЕНО**. Нельзя считать экспериментальные веса разрешёнными для Android или подтверждённой общей моделью. |

**Словарь статусов:** LIVE — вызов в действующем исходном пути, но не свидетельство Android device PASS; SHADOW — наблюдение без влияния на маршрут; ISOLATED — тестовый контур без живого вызова; LAB OPT-IN — выключено по умолчанию; UNVERIFIED — свидетельств недостаточно.

## 2. Доказанные проблемы на границах связей

**L-01 / Сигнал понимания → общая цель, OPEN.**
`TaskContext.Meaning` остаётся предметно узким (включая `downSteps`). `CognitiveRuntimeFeature.match` распознаёт жёсткую форму громкости, не использует полноценное значение из LocalBrain. Нельзя объявлять это универсальным пониманием задач и нельзя «лечить» словарём новых фраз.
**Следующий допустимый шаг:** проверка одного корректного переноса смысла (включая ограничения/unknown/отрицания) через существующие контракты без Android-исполнения.

**L-02 / Адресный сигнал слуха → внимание → владение задачей, OPEN.**
`CognitiveAttentionGate` участвует в `IsolatedCognitiveCycle`, но реальный голосовой исполнитель не подключён к нему как к целостному принятому сигналу. STOP исполняется существующими маршрутами `VoiceForegroundService`; advisory attention STOP не заменяет их.
**Следующий допустимый шаг:** read-only прослеживание сигналов и генераций с сохранением единственного владельца, без нового микрофонного сервиса.

**L-03 / Модель/память → цель, HOLD.**
LocalBrain работает в shadow. CELL не связано с Android-действиями. Это защитное ограничение, не дефект, который нужно обходить. Не активировать веса/CELL как исполнитель, не доверять synthetic provenance.

**L-04 / Общая обратная связь, OPEN.**
`CognitiveEvidenceReview` использует синтетический world в Stage C и ограничивает `MAX_ACTION_RECEIPTS=4`. Экспериментальный CG-05 допускает длинные серии (политика по умолчанию до 64 действий); полную проверку этих серий через `CognitiveEvidenceReview` заявлять нельзя. Не увеличивать лимит Review автоматически: сначала согласовать семантику receipts и бюджет реального контура.

**L-05 / STOP → финализация доказательства, PATCHED IN AUDIT BRANCH / HOST TEST NOT RUN.**
В исходном `AgentOrchestrator.run` ветка `GoalObserved` заранее вызывает `TaskEvidenceLedger.modelReturned` до возвращения владельцу. `TaskEvidenceLedger.terminal` запрещает затем заменить `RETURNED_UNVERIFIED` на `CANCELLED`. В `CognitiveRuntimeFeature.finish` и `AgentRuntime.executeLocal` проверка `GOAL_OBSERVED_UNATTRIBUTED` стоит раньше свежей проверки STOP.
**Внесённое минимальное исправление:** вызов `modelReturned` удалён из `AgentOrchestrator` до возврата владельцу; приоритет STOP изменён в `CognitiveRuntimeFeature.finish` и `AgentRuntime.executeLocal`. В существующий `CognitiveRuntimeIntegrationTest` добавлены две регрессии (STOP после наблюдения до финализации; обычное непричинное наблюдение). **Исполнение host-тестов в этой среде блокировано:** нет локального checkout приватного репозитория и отсутствует `json-20240303.jar` из проверенного test harness. Статическая проверка исходников не заменяет JVM/Android PASS. Поздний STOP после самой финализации остаётся отдельным конкурентным риском.

**L-06 / Trust boundary результата, PARTIAL.**
`LocalActionEvidence` считает типизированный success для volume/torch по проверяемому формату строки от ActionEngine; это не универсальная независимая аттестация всех целей. `CognitiveRuntimeFeature` при совпадении состояния пишет `GOAL_OBSERVED_UNATTRIBUTED` (причинность не установлена). Не обещать конечное подтверждение без отдельного Android readback.

**L-07 / Достоверность Stage C regression, TEST SCRIPT EXTENDED / NOT EXECUTED.**
`scripts/test_stage_c_real_shadow_continuity_jvm.sh` по замыслу загружает `TaskContext.kt` из закреплённого старого commit `778af131...` и сверяет Git blob, а не компилирует текущий `TaskContext.kt` ветки. Это полезно как исторический contract test, **но даже PASS не докажет совместимость актуального runtime с мостами Stage C**. Существующий `scripts/test_stage_c_real_shadow_continuity_jvm.sh` теперь запускает одинаковые JVM-случаи поочерёдно против закреплённой исторической версии и актуального `TaskContext.kt` из checkout; pinned blob check сохранён. Изменён только тестовый скрипт; в этой сессии он **не исполнен**, фактический PASS пока не подтверждён. Не сливать экспериментальные ветки ради теста.

**L-08 / Принятый голосовой смысл → Local Brain shadow: IMPLEMENTED IN LAB / ISOLATED JVM PASS / ANDROID UNVERIFIED.**
В исходном живом голосовом пути `VoiceForegroundService.executeCommand` сначала принимает `VoiceClarificationShadow.observeAccepted`, затем вызывает `AgentRuntime.matchLocal(command, observeShadow = shadowMeaning == null)`. Это подавление **сохраняется**: обычный `LocalBrainShadowObserver.observe` открывает новую `TaskContext` и вытеснил бы смысл двух ходов. Только Voice владеет уже принятой задачей.

**Минимальное подключение:** `VoiceClarificationShadow` после успешного второго пользовательского хода передаёт исходный текст первого хода и неизменённый `MeaningSnapshot` в новый default-метод существующего `LocalBrainShadowObserver.Sink.observeAcceptedMeaning`. Наблюдатель проверяет точное соответствие `TaskContext.meaning(token, epoch) == snapshot`, два USER_TURN, наличие количества и отсутствие условий, отрицаний, порядка и unsupported; при STOP, вытеснении владельца, подмене смысла или замене sink callback становится неактуальным. `LocalBrainFeature` использует уже существующий ограниченный one-worker/one-queue pool для inference, сверяет generation/epoch/meaning до и после загрузки весов. В borrowed-пути **нет `TaskContext.begin/advance/publish/close/cancel`, native preview, Android-dispatch, изменения маршрута или подтверждения результата**. Модельные гипотезы остаются только диагностикой. Исходная `LocalBrainFeature.enqueue` для независимо открытых задач сохраняет собственные стадии и cleanup. Загрузка модели, SHA-256 и зануление байтов вынесены в общую локальную helper-функцию без нового модуля. Lab opt-in/OFF по умолчанию сохраняется.

**Соседняя существующая связь не дублирована:** `AgentRuntime.clarifyShadowMeaning` уже может отправлять двухходовое значение в `CognitiveShadowPort.observeExistingStructuredVolumeMeaning`. Он продолжает отдельно проверять trust и provenance и не делегирует Android authority модели. Передача в локальные веса **не заменяет** этот маршрут, не согласовывает автономно планы и не подтверждает результат устройства.

**Проверки 23.10.2026 в текущей изолированной Linux/JVM-среде:** исходные `LocalBrainShadowObserver.kt`, `VoiceClarificationShadow.kt`, `LocalBrainFeature.kt`, `VoiceClarificationShadowTest.kt` сверены локальным `git hash-object` с исходными blob SHA GitHub. Компоненты скомпилированы Kotlin 1.9.0 с host Android-заглушками; `VOICE_CLARIFICATION_SHADOW_PASS 48`, `L08_BORROWED_ISOLATED_PASS 11`, `L08_VOICE_BORROWED_ISOLATED_PASS 14`. Кроме того, `L08_REAL_MODEL_BORROWED_HOST_PASS attempts=1 failures=0 native_previews=0`: использован исходный `LocalBrainFeature` и настоящие 79 099 байт `model-int8.bin` из ранее собранного Lab APK (SHA-256 совпал с `MODEL_SHA`); внешние Android/authority/GoalAdapter и `AgentRuntime` заменялись заглушками, `TaskContext` собран из проверенной текущей логики. Поэтому это **не** полный compile/runtime приложения.

**НЕ ПРОВЕРЕНО:** обычный `bash scripts/test_voice_clarification_shadow_jvm.sh` с исходным `AgentRuntime` (нет полного checkout приватного repo в локальной среде), Gradle Android compile/build и Samsung A52. Упомянутые JVM PASS относятся только к ограниченной изолированной проверке. Нельзя повышать их до Android/device PASS или объявлять весь межмодульный контур завершённым. Следующий интеграционный gate: официальный JVM-скрипт → Android Lab compile/assemble → device-проверка. До них L-08 — **source-implemented, host-isolated tested; not Android-verified**.

## 3. Последовательность без лишних модулей

1. Зафиксировать эту карту как точку архитектуры: **не** переписывать целиком Cognitive Core, Hearing, CELL или модель.
2. **L-05: source patch + две host-регрессии внесены в аудиторскую ветку.** Исполнить `bash scripts/test_cognitive_runtime_integration.sh` в полноценном checkout с проверенным `org.json` JAR; при FAIL исправить только установленную ошибку. Не менять native authority и OwnerGate.
3. На существующих контрактах доказать read-only маршрут адресного смысла: Hearing/TaskContext → актуальная цель → Core → handoff → simulated observations → обратная связь; проверить отмену/смену владельца, missing/negative/unsupported и ложный provenance. Не добавлять новых Android-команд.
4. Только после PASS шагов 2–3 обоснованно решать, какой **первый** реальный разрыв заслуживает подключения; последующая Android Lab-интеграция — отдельный проверенный gate.
5. До production: host/JVM → Android compile/assemble/lint → проверка реальной APK → Samsung A52/ресурсы. Проверки **не взаимозаменяемы**.

**Не делаем сейчас:** новую event bus, новый исполнитель, общий автотренинг весов, массовое CELL-подключение, Android-команды ради демонстрации. `Memory ≠ Permission`, `Intelligence ≠ Authority`.

## Результат проверки тестового скрипта в текущей среде

- **INSPECTED:** GitHub source `scripts/test_stage_c_real_shadow_continuity_jvm.sh` сверён по Git blob SHA-1 `7ea4f0581bf6b6d8cd8d8e1ab8acac3aa326d190` с точной локальной копией (`git hash-object` совпал).
- **TESTED — BASH SYNTAX PASS:** `bash -n scripts/test_stage_c_real_shadow_continuity_jvm.sh` выполнен на точной побайтовой копии в изолированном каталоге.
- **TESTED — JVM BLOCKED (exit 2):** попытка запуска `bash scripts/test_stage_c_real_shadow_continuity_jvm.sh` остановилась на `BLOCKED: pinned shadow commit unavailable locally: 778af13155108e2600795cd54cacfead420d5f61`. Доступны `kotlinc-jvm 1.9.0` и JDK 21, но **нет локального checkout / Git object**. Отсутствие полного checkout — реальный блокер, не ошибка Kotlin-теста.
- **UNVERIFIED:** результаты Stage C на старом и текущем `TaskContext`, CG-05 host-регрессии, Android compile/build и устройство. Никаких GitHub Actions или Work/Codex не запускалось.

## 4. Незакрытые условия приёмки

- [ ] Воспроизводимый общий read-only сигнал проходит реальные типы `Meaning`/identity/goal/feedback без synthetic-origin escalation.
- [ ] Просроченные события, другой владелец, STOP и отрицания прекращают обработку.
- [ ] Сохранено разделение `proposal` → `execution` → `readback` → `goal completion`.
- [ ] Испытаны статические контракты и фактические JVM/host тесты (команды/результаты записаны).
- [ ] Обновлённый Android Lab собран и проверен на Samsung A52 с замерами CPU/PSS/батареи (не доказано этим аудитом).

Следующий агент сначала сверяет актуальный SHA, существующие коммиты/тесты, а затем устраняет **только подтверждённый разрыв**.
