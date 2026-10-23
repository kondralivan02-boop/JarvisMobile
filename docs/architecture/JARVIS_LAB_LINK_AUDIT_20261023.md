# Jarvis Lab — фактическая карта адресных связей и разрывов (23.10.2026)

**Назначение:** технический срез связей ЕДИНОГО Jarvis перед любым расширением функций.
**Принцип:** [JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md](JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md).
**Проверенный исходный срез:** `feature/lab-cg05-runtime-integration-20261023` @ `b4151154a3d7b531e6ca635a03dbb49729839fd8`.
**Достоверность:** исходная карта — INSPECTED; последующая Stage C JVM-проверка на `705d1e9...` — PASS для pinned/current (см. результат ниже). L-05 — HOST JVM PASS (61 проверка, см. отдельный результат ниже). Android/DEVICE не проверены.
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

**L-05 / STOP → финализация доказательства, CLOSED / HOST JVM PASS.**
Исходный дефект: `AgentOrchestrator.run` финализировал `GoalObserved` раньше владельца; терминальный `RETURNED_UNVERIFIED` затем нельзя было заменить на `CANCELLED`. В baseline `705d1e9...` преждевременная запись уже удалена, а STOP поставлен перед наблюдением цели в `CognitiveRuntimeFeature.finish` и `AgentRuntime.executeLocal`. Исходный интеграционный набор реально прошёл: **59 checks**.
Дополнительно воспроизведена конкурентная ошибка: STOP между чтением `source.active() == true` и записью результата в ledger. Детерминированная регрессия с двумя latch упала на `STOP after active sample and before ledger commit must win`. Минимальное исправление в существующих `AgentCommandCancellation` и `CognitiveRuntimeFeature`: изменение epoch отмены и финализация ledger упорядочены общей короткой блокировкой; epoch повторно проверяется внутри неё. Callback `active()` и инвалидирование confirmation tickets остаются вне блокировки; Android dispatch и I/O под неё не добавлены.
**Подтверждение:** обновлённый интеграционный набор — **61 checks PASS**. Если epoch STOP изменён первым, задача получает `CANCELLED`, даже после наблюдения цели. Если запись результата завершена первой, последующий STOP не переписывает уже завершённую историю. Без отмены наблюдение остаётся `RETURNED_UNVERIFIED`, не `STATE_CONFIRMED`. Граница подтверждения — JVM с настоящими Runtime/Orchestrator/Cognitive Core и fixture Android engine/client; устройство не проверено.

**L-06 / Trust boundary результата, PARTIAL.**
`LocalActionEvidence` считает типизированный success для volume/torch по проверяемому формату строки от ActionEngine; это не универсальная независимая аттестация всех целей. `CognitiveRuntimeFeature` при совпадении состояния пишет `GOAL_OBSERVED_UNATTRIBUTED` (причинность не установлена). Не обещать конечное подтверждение без отдельного Android readback.

**L-07 / Достоверность Stage C regression, JVM PASS / PINNED + CURRENT.**
Изначально `scripts/test_stage_c_real_shadow_continuity_jvm.sh` проверял только `TaskContext.kt` из закреплённого commit `778af131...` и сверял Git blob. Такой исторический contract test сам по себе не доказывал совместимость актуального runtime с мостами Stage C. В baseline `705d1e9...` скрипт уже запускает одинаковые JVM-случаи поочерёдно против исторической и актуальной версий; pinned blob check сохранён. Теперь обе серии реально выполнены с PASS без изменения скрипта, runtime или тестов (подробности ниже). Ветки ради теста не сливались.

**L-08 / Принятый голосовой смысл → Local Brain shadow: IMPLEMENTED IN LAB / ISOLATED JVM PASS / ANDROID UNVERIFIED.**
В исходном живом голосовом пути `VoiceForegroundService.executeCommand` сначала принимает `VoiceClarificationShadow.observeAccepted`, затем вызывает `AgentRuntime.matchLocal(command, observeShadow = shadowMeaning == null)`. Это подавление **сохраняется**: обычный `LocalBrainShadowObserver.observe` открывает новую `TaskContext` и вытеснил бы смысл двух ходов. Только Voice владеет уже принятой задачей.

**Минимальное подключение:** `VoiceClarificationShadow` после успешного второго пользовательского хода передаёт исходный текст первого хода и неизменённый `MeaningSnapshot` в новый default-метод существующего `LocalBrainShadowObserver.Sink.observeAcceptedMeaning`. Наблюдатель проверяет точное соответствие `TaskContext.meaning(token, epoch) == snapshot`, два USER_TURN, наличие количества и отсутствие условий, отрицаний, порядка и unsupported; при STOP, вытеснении владельца, подмене смысла или замене sink callback становится неактуальным. `LocalBrainFeature` использует уже существующий ограниченный one-worker/one-queue pool для inference, сверяет generation/epoch/meaning до и после загрузки весов. В borrowed-пути **нет `TaskContext.begin/advance/publish/close/cancel`, native preview, Android-dispatch, изменения маршрута или подтверждения результата**. Модельные гипотезы остаются только диагностикой. Исходная `LocalBrainFeature.enqueue` для независимо открытых задач сохраняет собственные стадии и cleanup. Загрузка модели, SHA-256 и зануление байтов вынесены в общую локальную helper-функцию без нового модуля. Lab opt-in/OFF по умолчанию сохраняется.

**Соседняя существующая связь не дублирована:** `AgentRuntime.clarifyShadowMeaning` уже может отправлять двухходовое значение в `CognitiveShadowPort.observeExistingStructuredVolumeMeaning`. Он продолжает отдельно проверять trust и provenance и не делегирует Android authority модели. Передача в локальные веса **не заменяет** этот маршрут, не согласовывает автономно планы и не подтверждает результат устройства.

**Проверки 23.10.2026 в текущей изолированной Linux/JVM-среде:** исходные `LocalBrainShadowObserver.kt`, `VoiceClarificationShadow.kt`, `LocalBrainFeature.kt`, `VoiceClarificationShadowTest.kt` сверены локальным `git hash-object` с исходными blob SHA GitHub. Компоненты скомпилированы Kotlin 1.9.0 с host Android-заглушками; `VOICE_CLARIFICATION_SHADOW_PASS 48`, `L08_BORROWED_ISOLATED_PASS 11`, `L08_VOICE_BORROWED_ISOLATED_PASS 14`. Кроме того, `L08_REAL_MODEL_BORROWED_HOST_PASS attempts=1 failures=0 native_previews=0`: использован исходный `LocalBrainFeature` и настоящие 79 099 байт `model-int8.bin` из ранее собранного Lab APK (SHA-256 совпал с `MODEL_SHA`); внешние Android/authority/GoalAdapter и `AgentRuntime` заменялись заглушками, `TaskContext` собран из проверенной текущей логики. Поэтому это **не** полный compile/runtime приложения.

**НЕ ПРОВЕРЕНО:** обычный `bash scripts/test_voice_clarification_shadow_jvm.sh` с исходным `AgentRuntime` (нет полного checkout приватного repo в локальной среде), Gradle Android compile/build и Samsung A52. Упомянутые JVM PASS относятся только к ограниченной изолированной проверке. Нельзя повышать их до Android/device PASS или объявлять весь межмодульный контур завершённым. Следующий интеграционный gate: официальный JVM-скрипт → Android Lab compile/assemble → device-проверка. До них L-08 — **source-implemented, host-isolated tested; not Android-verified**.

## 3. Последовательность без лишних модулей

1. Зафиксировать эту карту как точку архитектуры: **не** переписывать целиком Cognitive Core, Hearing, CELL или модель.
2. **L-05 закрыт на HOST JVM:** 61 интеграционная проверка PASS, включая STOP между чтением активности и фиксацией ledger. Результаты и границы подтверждения приведены ниже. Native authority и OwnerGate не изменены.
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

## Подтверждённый результат L-05 (23.10.2026)

Работа выполнена в отдельной локальной ветке `fix/l05-stop-finalization-20261023`, от `65d5f4c0898ee1781c0917a342d06640e4f68e23` (предыдущая запись Stage C). Проверенный HEAD исходной удалённой ветки — `705d1e9da6f0499e24a45386d1153a9453504dee`; исходные рабочие изменения отсутствовали. В существующую sparse-копию добавлены только необходимые файлы baseline, каждый сверён по Git blob SHA-1. Полный checkout не заявляется.

Среда: Kotlin 1.9.0, OpenJDK 17.0.20; `org.json:json:20240303` проверен по SHA-256 `3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed`. Kotlin добавлен в PATH, `JARVIS_TEST_JSON_JAR` указывает на этот JAR вне репозитория.

| Фактически выполненная команда | Результат |
|---|---|
| `bash scripts/test_cognitive_runtime_integration.sh` — baseline | PASS, 59 checks |
| Та же команда с новой регрессией, до исправления | FAIL: `STOP after active sample and before ledger commit must win` |
| Та же команда после исправления | PASS, 61 checks |
| `bash scripts/test_agent_runtime_cancellation.sh` | PASS, 29/29 |
| `bash scripts/test_confirmation_ticket_gate.sh` | PASS, 35/35 |
| `bash scripts/test_task_evidence_ledger.sh` | CompletionVerifier PASS; TaskEvidenceLedgerTest PASS (proof gate, cancellation, bounds, concurrency, latency) |

Stage C повторён по технической причине: изменён общий `AgentCommandCancellation`, который компилируется этим скриптом. Первый запуск после исправления: pinned — 7/7 PASS; current — первые 5 наборов PASS, затем `HARDEN_FAIL concurrent cancel during propose rejects: Check failed.`, exit 1. Остаточные current/общие наборы в этом запуске не исполнялись. Проверенный исходник `StageCHardeningAuditTest` одновременно стартует proposer/canceller и после обоих `join` требует live owner для ранее полученного `OwnedProposal`; порядок «proposal завершён → cancel → assertion» разрешён барьером и нарушает это ожидание. Данный probe и `TaskOwnershipContract.cancel` не вызывают изменённый `AgentCommandCancellation`. Тест и ownership-код не менялись; первое падение не скрывается повторным запуском.

Повторный `bash scripts/test_stage_c_real_shadow_continuity_jvm.sh` без изменений исходников — **PASS, exit 0**, pinned/current по 7 наборов и 2 общих (16 JVM main). Нестабильность существующего конкурентного probe остаётся подтверждённым ограничением регрессионного набора. SHA-256 первого лога: `30af4b863802078a340f9dd6a8a43791d89df8e4fb883dd605bdf337a323ed5b`; повторного: `44739c274f60e273f6b8ddcf8bd2fe807f7f5efd0653ece8d360e313145591c3`.

`git diff --check` — PASS. Изменены только два существующих production-файла, один интеграционный тест и этот аудит.

SHA-256 stdout/stderr интеграционных запусков: baseline `c0a7cd28688918747d04625f905dd6cbe34e42b51c77c1c30388194871045fa3`; RED `1c8bc87f1a779eb222bd8e462e5c66f62dd96ca4899f445729ffe417c765238d`; GREEN `98c724be20510e6b8b360e96a93bfd8750761a355a2ce113ef28a936082bfc9b`.

Проверен порядок в исходниках: Orchestrator возвращает наблюдение без терминальной записи; владелец финализирует с приоритетом STOP; `AgentRuntime.executeLocal` проверяет отмену перед успешным результатом и повторно перед публикацией. Набор интеграции сохраняет проверки owner/permission/confirmation, остановки/отключения, ошибок исполнителя, отсутствия прогресса и бюджетов. Обратного захвата блокировки epoch из ledger нет; invalidation ticket gate вызывается после освобождения epoch. Новые модули, Android-команды, права или исполнительные механизмы не добавлены.

**Граница:** host/JVM PASS не заменяет Android compile/assemble/lint и испытание APK на устройстве; они в этой работе не выполнялись. Остальные архитектурные разрывы не изменялись. Push, merge, reset, GitHub Actions и изменение `main` не выполнялись.

## 4. Незакрытые условия приёмки

- [ ] Воспроизводимый общий read-only сигнал проходит реальные типы `Meaning`/identity/goal/feedback без synthetic-origin escalation.
- [ ] Просроченные события, другой владелец, STOP и отрицания прекращают обработку.
- [ ] Сохранено разделение `proposal` → `execution` → `readback` → `goal completion`.
- [ ] Испытаны статические контракты и фактические JVM/host тесты (команды/результаты записаны).
- [ ] Обновлённый Android Lab собран и проверен на Samsung A52 с замерами CPU/PSS/батареи (не доказано этим аудитом).

Следующий агент сначала сверяет актуальный SHA, существующие коммиты/тесты, а затем устраняет **только подтверждённый разрыв**.

## Малое исправление L-07 (23.10.2026)

По отдельному поручению владельца L-05 и L-08 не изменялись. Просмотрены существующие границы L-01 (`CognitiveVolumeMeaningPort`), L-02 (`CognitiveAttentionGate`/`IsolatedCognitiveCycle`), L-03 (shadow/authority restrictions), L-04 (`CognitiveEvidenceReview`), L-06 (`LocalActionEvidence`) и L-07 (Stage C). Архитектурные ограничения L-01–L-04/L-06 не объявляются закрытыми и не обходятся ради мелкого исправления.

Исправлен подтверждённый в предыдущем запуске дефект теста L-07: `concurrent cancel during propose rejects` запускал два потока через barrier, допускавший полное завершение proposal до отмены; затем после обоих join ошибочно требовал живого владельца для такого результата. Это давало ложное падение без нарушения runtime-контракта.

В существующем `StageCHardeningAuditTest` два latch теперь останавливают post-reasoning live sample до повторной проверки ownership. Главный поток отменяет binding, затем разрешает продолжение. Все 40 повторений строго требуют `Rejected`, отсутствие ошибок рабочего потока и его завершение за ограниченное время. Допуск успешного proposal убран, проверки не ослаблены. Существующая отдельная проверка `stale OwnedProposal must not remain revealable after cancel` сохранена. Production-код и контрольная сумма исторического TaskContext не менялись.

Фактически выполнено: `bash scripts/test_stage_c_real_shadow_continuity_jvm.sh` (Kotlin 1.9.0 / OpenJDK 17.0.20) — **PASS, exit 0**: pinned/current по 7 наборов плюс 2 общих, всего 16 JVM main. Исправленный probe прошёл 40 повторений для каждого варианта. SHA-256 stdout/stderr: `44739c274f60e273f6b8ddcf8bd2fe807f7f5efd0653ece8d360e313145591c3`. `git diff --check` — PASS. Android build/device не выполнялись. Изменены только существующий тест и эта запись аудита; push/merge/Actions не выполнялись.

## Узкая регрессия L-06: ошибка → успех → ответ модели (23.10.2026)

Проверен существующий путь `AgentRuntime.plan` → `AgentOrchestrator` → `TaskEvidenceLedger`. В Orchestrator уже имеется накопительный `hadActionFailure`, который имеет приоритет при итоговом ответе; receipts ledger хранят счётчики ошибок и успехов отдельно. Production-исправление для проверяемого случая не потребовалось.

В существующий `CognitiveRuntimeIntegrationTest` добавлена регрессия стабильной политики (Lab expansion OFF): первое Android-действие возвращает ошибку, следующее — успешный readback, затем модель отвечает «Готово». Проверяются три обращения к модели, один успешный dispatch, сохранение обоих результатов, итог «Не удалось выполнить одно из действий» и ledger `total=2, failed=1, stateConfirmed=1`. Реальные Runtime/Orchestrator/ledger исполняются на JVM, Android engine и модель — существующие fixtures. Сценарий не доказывает реальное состояние Android или общую аттестацию результата; L-06 остаётся PARTIAL. L-05/L-08 и их реализация не изменялись. Архитектура единого Jarvis и gates authority сохранены.

Фактически выполнено: `bash scripts/test_cognitive_runtime_integration.sh` с проверенным `JARVIS_TEST_JSON_JAR` и Kotlin в PATH — **PASS, 65 checks, exit 0** (61 прежняя + 4 новых). SHA-256 stdout/stderr: `2feff4455d8df8f91170c71582d329b7791639aab8326fe699769a4c20903115`. `git diff --check` — PASS. Stage C не повторялся: production-код не изменён. Android build/device не запускались; push/merge/Actions не выполнялись.


## Интеграция L-05–L-08: локальный Android gate, 23.10.2026

Исходная точка: `test/l06-retain-action-failure-20261023` @
`31a71dab88b98138f42877d5ee5de5421b1352c5`. В отдельную ветку
`integration/lab-l05-l08-20261023` перенесён только итоговый L-08 diff
от общего предка `705d1e9da6f0499e24a45386d1153a9453504dee` до
`cb8afb3a91954af6e4cf14a017eacdc4c2b180a1`. Все пять файлов применились
трёхсторонним патчем без конфликтов; записи L-05/L-06/L-07 сохранены.

Код финализации STOP из `fb4a224`, AgentCommandCancellation, AgentRuntime,
AgentOrchestrator и L-06 regression сохранены побайтно относительно базы.
OwnerGate, Android authority, permissions и исполнители не изменялись.
L-08 заимствует принятый смысл для ограниченного shadow inference; он не
владеет голосовой задачей, не закрывает её и не даёт права Android dispatch.
Флаги экспериментов по умолчанию не включаются.

Фактически выполнено в полном checkout, Kotlin 2.2.10 / JDK 17:
- `bash scripts/test_cognitive_runtime_integration.sh`: **65 PASS**,
  включая конкурентную финализацию STOP и ошибку действия перед успехом.
- `bash scripts/test_stage_c_real_shadow_continuity_jvm.sh`: **PASS**,
  исторический pinned и текущий TaskContext; ownership-наборы тоже PASS.
- `bash scripts/test_voice_clarification_shadow_jvm.sh`: **48 PASS**
  с настоящим AgentRuntime, а не только ограниченной сборкой из L-08.
- Валидаторы Lab local authority, Lab variant, operation authority,
  confirmation lifecycle и shared runtime: **PASS**.
- `git diff --check`: **PASS**.

Выявлен устаревший version-only assert в `validate_lab_local_authority.py`:
он требовал Lab v8 при уже существующей v13. Наблюдён FAIL, затем проверка
согласована с действующим Lab variant contract (одна Lab version >=13,
обычная версия остаётся 7). Проверки полномочий не удалены и не ослаблены.

Android compile/assemble и проверка подписи — следующий gate; фактический
результат сохраняется вместе с APK вне исходников. JVM PASS не доказывает
Android runtime. Samsung A52, влияние на Hearing, RAM/CPU/батарея и реальная
конкурентность устройства **UNVERIFIED**. L-06 остаётся PARTIAL.
Push/Actions/main/защищённые ветки не затрагиваются.
