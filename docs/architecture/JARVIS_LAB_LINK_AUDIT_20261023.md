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

**L-08 / Два наблюдателя — один TaskContext, ARCHITECTURAL GAP / SAFE BY DESIGN TODAY.**
Актуальный `VoiceForegroundService.executeCommand` сначала вызывает `VoiceClarificationShadow.observeAccepted(command, "voice:$traceId", ...)`, затем `AgentRuntime.matchLocal(command, observeShadow = shadowMeaning == null)`. Для распознанной двухэтапной фразы `VoiceClarificationShadow` вызывает `TaskContext.begin(epoch)` и `AgentRuntime.beginShadowMeaning`; сформированный `MeaningToken` сохраняет taskId/generation/epoch/revision. При `shadowMeaning != null` отдельное наблюдение `LocalBrainShadowObserver.observe` **намеренно отключено**. Это необходимо: его реализация самостоятельно вызывает `TaskContext.begin(epoch)`, а `TaskContext` содержит один process-local `Slot`; повторное открытие вытеснило бы первоначальную структурированную задачу и сделало её токен устаревшим. `LocalBrainShadowObserver.install` также вызывает `TaskContext.invalidateAll` при смене режима.

**Доказательство:** `app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt` (около строки 839–842); `voice/VoiceClarificationShadow.kt` (`observeAccepted`); `agent/runtime/LocalBrainShadowObserver.kt` (`observe`, `install`); `agent/runtime/TaskContext.kt` (`begin`, `invalidateAll`, `isMeaningFresh`). Наличие этого подавления — **защита**, а не баг. Не убирать `observeShadow = shadowMeaning == null` ради кажущейся «сквозной интеграции».

**Текущая уже существующая связь:** `AgentRuntime.clarifyShadowMeaning` после принятого второго хода вызывает `observeExistingStructuredVolumeMeaning`, но только если включён `CognitiveShadowPort`. Эта функция читает `TaskContext.currentMeaningIfFresh`, проверяет provenance пользовательских ходов и свежесть владельца, а также предоставляет повторные проверки STOP/meaning revision для read-only `CognitiveShadowPort.observe`. Следовательно, **одна часть переноса структурированного смысла в когнитивный shadow уже реализована**, и создавать второй её аналог нельзя. Это не доказывает подключение локальных весов `LocalBrainFeature` к этому смыслу: её `Sink.enqueue` по-прежнему работает с отдельной задачей, открываемой через `LocalBrainShadowObserver.observe`, либо пропускается с `observeShadow=false`.

**Критическая граница владения:** нельзя просто передать голосовой `TaskContext.Task` в существующий `LocalBrainFeature.enqueue`: эта асинхронная обработка вызывает `TaskContext.advance(..., INSPECTING)` и в `finally` закрывает/отменяет задачу, очищая связанный `MeaningSnapshot`. Невладеющий read-only потребитель обязан **не переводить** чужую задачу по стадиям, **не закрывать** её и **не очищать** контекст при завершении. Иначе потеряется второе уточнение либо появится гонка `close` с `clarifyMeaning`. Обязателен отрицательный JVM-тест для такого сценария перед любым runtime-включением.

**Минимальная архитектурная цель:** без второго task/runtime/executor разрешить read-only потребителю модели/внимания использовать **уже принятое** `MeaningSnapshot` существующей задачи, не вызывая ещё раз `TaskContext.begin`. Проверять taskId, requestGeneration, cancellationEpoch, revision и текущий STOP **до и после** асинхронной операции; модельная гипотеза не переписывает пользовательский смысл и не выбирает Android-route. Действующий `TaskContext.currentMeaningIfFresh` уже предоставляет read-only извлечение, но его наличие **не является** доказательством безопасной сквозной доставки. Нужны тесты на двухходовое уточнение, OFF/ON, STOP, устаревший callback и вытеснение предыдущей задачи.

**Решение текущего аудита:** NO RUNTIME CHANGE. До host/JVM PASS Stage C и подтверждения общей identity-семантики не менять живой Voice/Hearing или `TaskContext` и не включать автономное наблюдение второй моделью.

**L-08 / тестовый контракт, TEST ADDED / JVM UNVERIFIED:** в существующий `tests/kotlin/VoiceClarificationShadowTest.kt` добавлен узкий регрессионный сценарий: `AgentRuntime.matchLocal(observeShadow = false)` сохраняет `MeaningToken` двухходового уточнения; отдельный `LocalBrainShadowObserver.observe` действительно вытесняет слот и делает старое значение недействительным; `VoiceClarificationShadow.reset` не отменяет чужую новую задачу. Изменён только JVM-тест, не runtime. В этой сессии нет доступа к полному checkout приватного репозитория; `bash scripts/test_voice_clarification_shadow_jvm.sh` **ещё не выполнен**, поэтому PASS не заявляется. Негативный сценарий независимого observer — демонстрация границы, не новая допустимая live-интеграция.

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
