# Jarvis Lab — фактическая карта адресных связей и разрывов (23.10.2026)

**Назначение:** технический срез связей ЕДИНОГО Jarvis перед любым расширением функций.
**Принцип:** [JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md](JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md).
**Проверенный исходный срез:** `feature/lab-cg05-runtime-integration-20261023` @ `b4151154a3d7b531e6ca635a03dbb49729839fd8`.
**Достоверность:** исходная карта — INSPECTED; последующая Stage C JVM-проверка на `705d1e9...` — PASS для pinned/current (см. результат ниже). Android/DEVICE не проверены.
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

**L-07 / Достоверность Stage C regression, JVM PASS / PINNED + CURRENT.**
Изначально `scripts/test_stage_c_real_shadow_continuity_jvm.sh` проверял только `TaskContext.kt` из закреплённого commit `778af131...` и сверял Git blob. Такой исторический contract test сам по себе не доказывал совместимость актуального runtime с мостами Stage C. В baseline `705d1e9...` скрипт уже запускает одинаковые JVM-случаи поочерёдно против исторической и актуальной версий; pinned blob check сохранён. Теперь обе серии реально выполнены с PASS без изменения скрипта, runtime или тестов (подробности ниже). Ветки ради теста не сливались.

## 3. Последовательность без лишних модулей

1. Зафиксировать эту карту как точку архитектуры: **не** переписывать целиком Cognitive Core, Hearing, CELL или модель.
2. **L-05: source patch + две host-регрессии внесены в аудиторскую ветку.** Исполнить `bash scripts/test_cognitive_runtime_integration.sh` в полноценном checkout с проверенным `org.json` JAR; при FAIL исправить только установленную ошибку. Не менять native authority и OwnerGate.
3. На существующих контрактах доказать read-only маршрут адресного смысла: Hearing/TaskContext → актуальная цель → Core → handoff → simulated observations → обратная связь; проверить отмену/смену владельца, missing/negative/unsupported и ложный provenance. Не добавлять новых Android-команд.
4. Только после PASS шагов 2–3 обоснованно решать, какой **первый** реальный разрыв заслуживает подключения; последующая Android Lab-интеграция — отдельный проверенный gate.
5. До production: host/JVM → Android compile/assemble/lint → проверка реальной APK → Samsung A52/ресурсы. Проверки **не взаимозаменяемы**.

**Не делаем сейчас:** новую event bus, новый исполнитель, общий автотренинг весов, массовое CELL-подключение, Android-команды ради демонстрации. `Memory ≠ Permission`, `Intelligence ≠ Authority`.

## Предыдущая попытка проверки (историческая запись)

- **INSPECTED:** GitHub source `scripts/test_stage_c_real_shadow_continuity_jvm.sh` сверён по Git blob SHA-1 `7ea4f0581bf6b6d8cd8d8e1ab8acac3aa326d190` с точной локальной копией (`git hash-object` совпал).
- **TESTED — BASH SYNTAX PASS:** `bash -n scripts/test_stage_c_real_shadow_continuity_jvm.sh` выполнен на точной побайтовой копии в изолированном каталоге.
- **TESTED — JVM BLOCKED (exit 2):** попытка запуска `bash scripts/test_stage_c_real_shadow_continuity_jvm.sh` остановилась на `BLOCKED: pinned shadow commit unavailable locally: 778af13155108e2600795cd54cacfead420d5f61`. Доступны `kotlinc-jvm 1.9.0` и JDK 21, но **нет локального checkout / Git object**. Отсутствие полного checkout — реальный блокер, не ошибка Kotlin-теста.
- **UNVERIFIED:** результаты Stage C на старом и текущем `TaskContext`, CG-05 host-регрессии, Android compile/build и устройство. Никаких GitHub Actions или Work/Codex не запускалось.

## Подтверждённый результат Stage C JVM (23.10.2026)

**СТАТУС: PASS.** Неизменённый `scripts/test_stage_c_real_shadow_continuity_jvm.sh` выполнен полностью, exit **0**. Исправления Kotlin-кода и тестов не потребовались. Предыдущий блокер отсутствующего Git-объекта для этой проверки устранён; запись выше сохранена как история первой попытки.

Проверенный baseline: ветка `audit/jarvis-neural-link-circuit-20261023`, HEAD `705d1e9da6f0499e24a45386d1153a9453504dee`. До записи результата `git status --short` пуст. `origin` — `https://github.com/kondralivan02-boop/JarvisMobile.git`.

Из-за отсутствия Git-авторизации обычный clone не выполнен. Через разрешённое подключение GitHub прочитаны Git commit/tree/blob records и восстановлена локальная shallow/sparse копия: 34 файла, необходимых для Stage C и обязательных инструкций. Все импортированные деревья, оба commit-объекта и каждый исходник проверены по исходному Git SHA-1; импорт подписанного исторического commit сохраняет его signature/payload. Отсутствующие несвязанные blobs и родительская история не загружались. Это не полный checkout и не полная проверка целостности репозитория. Никакие исторические исходники или контрольные суммы не изменялись.

Подтверждены:

- `git cat-file -e '778af13155108e2600795cd54cacfead420d5f61^{commit}'` — exit 0.
- Исторический `TaskContext.kt`: blob `ee8a6ff8d9034970f7473bba5e86faa5324ab0d3`.
- Актуальный `TaskContext.kt`: blob `ba14ee189160556a64044b7d7492576bbdf396e9`.
- Неизменённый тестовый скрипт: blob `7ea4f0581bf6b6d8cd8d8e1ab8acac3aa326d190`.
- Kotlin JVM compiler **1.9.0**, OpenJDK **17.0.20**. Compiler/runtime JAR получены из Maven Central, SHA-1 каждого сверён с опубликованным checksum. Инструменты находятся вне репозитория.

Выполненная команда (после добавления установленного Kotlin в PATH):

```bash
bash scripts/test_stage_c_real_shadow_continuity_jvm.sh
```

| Набор / результат JVM | pinned | current |
|---|---|---|
| `STAGE_C_REAL_TASK_CONTEXT_PASS` | 23 checks | 23 checks |
| `STAGE_C_VERTICAL_SIGNAL_FLOW_PASS` | 21 checks | 21 checks |
| `STAGE_C_VOLUME_MEANING_PASS` | 22 checks | 22 checks |
| `STAGE_C_MEANING_SOURCE_PASS` | 10 checks | 10 checks |
| `TASK_OWNED_REASONING_GATE_PASS` | 20 checks | 20 checks |
| `STAGE_C_HARDENING_AUDIT_PASS` | 10 probes, 0 failures | 10 probes, 0 failures |
| `STAGE_C_RESIDUAL_HARDENING_PASS` | 13 probes, 0 failures | 13 probes, 0 failures |

Общие завершающие наборы: `TASK_OWNERSHIP_CONTRACT_PASS checks=16`; `TASK_OWNERSHIP_AUDIT_PASS` (4 probes). Всего **16 успешных JVM-запусков тестовых main**; весь shell-скрипт завершился exit 0. SHA-256 полного stdout/stderr этого запуска: `44739c274f60e273f6b8ddcf8bd2fe807f7f5efd0653ece8d360e313145591c3`.

Реально исполнены отрицательные сценарии: STOP до передачи и во время propose, смена владельца/поколения запроса, устаревшая ревизия смысла, чужие/совпадающие task IDs, подмена MODEL/CELL provenance, cloud ledger и непривилегированный synthetic world. Проверки не ослаблены; исходники runtime, мостов и тестов совпадают с baseline. Это ограниченное подтверждение существующих JVM-контрактов, не доказательство всех возможных конкурентных interleavings.

Компилятор выдал по 5 предупреждений на вариант: 4 лишних cast и deprecated Java `isAccessible` в тесте. Ошибок компиляции/тестов нет; предупреждения не исправлялись ради расширения области работы.

**Не проверено этим запуском:** L-05/CG-05 host integration, Android compile/assemble/lint, APK и устройство. Обучение весов, CELL-интеграция и новые Android-команды не выполнялись. Единственный агент и действующие ограничения authority сохранены; GitHub Actions, push, merge, reset/rebase/cherry-pick не выполнялись, `main` не изменялась.

## 4. Незакрытые условия приёмки

- [ ] Воспроизводимый общий read-only сигнал проходит реальные типы `Meaning`/identity/goal/feedback без synthetic-origin escalation.
- [ ] Просроченные события, другой владелец, STOP и отрицания прекращают обработку.
- [ ] Сохранено разделение `proposal` → `execution` → `readback` → `goal completion`.
- [ ] Испытаны статические контракты и фактические JVM/host тесты (команды/результаты записаны).
- [ ] Обновлённый Android Lab собран и проверен на Samsung A52 с замерами CPU/PSS/батареи (не доказано этим аудитом).

Следующий агент сначала сверяет актуальный SHA, существующие коммиты/тесты, а затем устраняет **только подтверждённый разрыв**.
