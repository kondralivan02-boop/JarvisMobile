# JARVIS LAB — ПЕРЕДАЧА НОВОМУ ЧАТУ (23.10.2026)

**Это проверяемый GitHub-якорь для восстановления контекста без доступа к старому ChatGPT-чату.** Историческое имя приватного репозитория: `kondralivan02-boop/JarvisMobile`; активный продукт: Jarvis Lab (`io.jarvis.mobile.lab`). Это отдельная documentation-ветка, **не** изменение рабочего CG-05 HEAD и **не** весь дословный экспорт приватного чата. Полный пользовательский экспорт в ZIP был подготовлен отдельно в ChatGPT.

## ТЕКУЩАЯ ТОЧКА И БЛОКЕР

Рабочая feature-ветка: `feature/lab-cg05-runtime-integration-20261023`. Исходный GitHub HEAD (проверен чтением): `42b910ac73585a4e08e0df48dfb70d768ffe04cb`. В ней **2 commits** относительно предшествующего `340dc0aef29a84830983b76dc6100956c2c60e86`, 36 изменённых файлов. Коммит реализации: `e1c9b376cc5781a3decd5edd2ecb3cfef58df3a8`; исправление версии APK: `42b910ac73585a4e08e0df48dfb70d768ffe04cb`.

**Незакрытая задача №1: доставить владельцу реальный подписанный APK v13.** Предыдущий Codex оставил его в своей изолированной /workspace среде, пользователь его скачать не может. Извлечь именно файл `JarvisLab-CG05-42b910ac-v13.apk`, подтвердить байты/подпись и опубликовать согласно `docs/ARTIFACT_STORAGE_POLICY.md` в приватном GitHub и Google Drive папке «Тесты Jarvis Lab» (ID `1OBJN3j0mPmJtghawMQ1efDGf5a5S5hKt`). **Не выдумывать ссылку** и не считать манифест/исходники/старый unsigned v10 APK бинарником v13. Если прямого доступа к Codex workspace нет — честный блокер, нужен authorized Codex/Work источник или проверенная повторная сборка.

По отчёту Codex идентичность v13: 53 489 060 bytes; applicationId `io.jarvis.mobile.lab`; versionCode 13; BUILD_REF `42b910ac73585a4e08e0df48dfb70d768ffe04cb`; SHA-256 `5deb0e882224cc0c205d80abc5bbaa4db5ab88a9bae7b3fb3cb7c4e8f1e854f4`; apksigner v2/v3 PASS; zipalign PASS; сертификат сопоставлен с сохранённой signed v9, но **не** с фактически установленным приложением. APK байты в этом чате отсутствуют, DEVICE TEST NOT RUN.

## ЧТО УЖЕ РЕАЛИЗОВАНО

Архитектура единая: `AgentRuntime → AgentOrchestrator → ActionEngine → AndroidOperationAuthority`. Код CG-05 добавил `AgentExecutionPolicy.kt`, `CognitivePlanSource.kt`, `CognitiveRuntimeFeature.kt`, Lab настройки и тесты. Единственный реальный безопасный путь сейчас — **точный запрос «громкость N процентов», N=0..100** → read-only Android volume observation → GoalReasoningCore/Handoff → существующие проверки разрешений/STOP/confirmation → старый ActionEngine → новый readback/replan. **Не** полный generic autonomous agent и **не** универсальное понимание речи. Build feature `JARVIS_LAB_COGNITIVE_RUNTIME_ENABLED=true` должен быть явно выбран при сборке, runtime переключатель OFF по умолчанию и после рестарта. Стабильные варианты и эксперимент OFF сохраняют прежние 4 Android actions/5 rounds.

Для opt-in Lab бюджет конечный, по умолчанию 64 Android actions, 129 rounds, 24 фактических HTTP attempts, 120 seconds; на repeated action/unchanged state и трёх unchanged observations — stop. Дополнительные 8/12/20 шагов выполнены только с **host fixtures**, не на Samsung. Дедлайн между этапами не отменяет уже заблокированный Binder/HTTP call. Исправлена race: выключение эксперимента после routing отменяет старый Match, не допускает одношаговый fallback. CELL, Weight Lab, OwnerGate, ActionEngine, AndroidOperationAuthority в CG-05 не меняли. Путь готов к **первому реальному тесту**, не production.

Результаты **по переданному пользователем отчёту Codex**, не независимо запущены здесь: integration 55 PASS; policy 93 PASS; handoff/provenance 37 PASS; native volume 51 PASS; confirmation 35 PASS; authority 21 PASS; связанные регрессии PASS, 12 validators PASS; `:app:assembleLab` BUILD SUCCESSFUL; `:app:lintLab` 0 errors/75 warnings; diff-check PASS. **Shadow suite 32 PASS / 40 FAIL / 3 INCONCLUSIVE**; на старом base было то же. Нельзя «починить» ослаблением доверенных наблюдений: `CognitiveShadowPort` HOLD, caller-labelled `DEVICE_ADAPTER` не является attestation.

Первый телефонный тест: только проверенный собственный APK v13; сверить сертификат установленной копии; после установки повторно включить `JarvisAccessibilityService`; проверить LOCAL_APP/разрешения, медиа пауза; явно включить experiment; текст «громкость 20 процентов»; наблюдать фактический уровень/receipt; STOP, OFF, restart должен быть OFF. На device нет никаких подтверждений CG-05 пока.

## ЗАЧЕМ ПРОЕКТ

Владелец строит **самостоятельного автономного локального AI-агента**, не «чатбот с 42 командами» и не вторую оболочку OpenAI. Jarvis должен понимать смысл, ставить цель, воспринимать актуальное устройство, планировать, безопасно действовать через **один** ActionEngine, независимо подтверждать эффекты, перепланировать и сохранять подтверждённый полезный контекст в CELL. Не добавлять новую ветку if/else ради новой русской фразы; исправлять механизм интерпретации/наблюдения, а не раздувать словарь. Быстрые фиксированные офлайн действия сохранять. OpenAI — опциональный интеллектуальный провайдер, не источник permission. Пользователь хочет больше свободы выполнения **без снятия безопасности**.

Принципы: **Memory ≠ Permission; Context ≠ Command; History ≠ Current State; Intelligence ≠ Authority; dispatch ≠ success; model response ≠ Android proof**. Не переписывать AgentRuntime/ActionEngine ради концепции, не создавать второго автономного Android executor.

С 20.10.2026 продуктовое решение для Lab: не требовать привязки локальных действий к старому устройству или OpenAI аккаунту; сохранять локальные Android права, context lock/STOP/confirmation; stable owner-bound поведение до отдельной проверенной миграции не менять.

## ДРУГИЕ ПОДСИСТЕМЫ

**Local Brain/собственные веса**: `lab-research/local-brain`. v0 linear 45/56 frozen; v1 char-CNN 3939 параметров, 29/56; **v2** собственная residual tanh MLP 78 995 параметров, 49/56, 36/36 выбранных кандидатов верны на **небольшом синтетическом** frozen split; без независимого veto — **6 ложных action-кандидатов** на safety. JLB2 INT8 79 099 bytes, SHA-256 `ff7cd0f3b4db55fdc55593988f3240d06e6696ae91a20563dfe755b07ca1518c`. В Android Lab asset и Kotlin inference есть, но **shadow only OFF**, не вызывает ActionEngine, не маршрутизирует реальные задачи. `JARVIS_LAB_LOCAL_BRAIN_SHADOW_ENABLED=true` лишь предоставляет опцию Lab + RAM opt-in. Нет независимого user speech/device accuracy. Следующий шаг не бездумно обучить V3, а интегрировать и измерить реальное обобщение.

**Weight Lab**: `research/weight_lab`, ветка `experiment/cognitive-cell-weight-integration-20261021` @ `459c4eb7...` — исследование continual learning, Ed25519 approval/gates/rollback; модельные изменения не promoted (PENDING_OWNER_APPROVAL), нет Android execution. Контракт 4 условий Cognitive Core±CELL±weights — **EXPERIMENTAL/OFF**; не считать работающей сквозной нейросетевой связкой.

**CELL**: `cell-07-memory-module-interfaces` @ `7ae7a8b5...`. Типы инструкций/предпочтений/исправлений/проектного/временного контекста, статусы candidate/confirmed/expired/revoked, lifecycle OFF/DELETE/WIPE, тестовые AES-GCM/private storage/recovery стенды. Полная production memory integration **не доказана**. CELL не выдаёт authority и не превращает старое воспоминание в текущее наблюдение.

**Слух**: локальный Silero VAD 5.1 + sherpa-onnx streaming Zipformer small RU Vosk INT8; assets locked `scripts/hearing_models.lock.json`. **TTS** Samsung A52: `TTS_NO_OFFLINE_RU_VOICE`; voice inventory и причина ещё уточнялись на ветке `fix/lab-speech-e3-3-tts-init-diagnostics-20261021` @ `258f7609...`. Piper Ruslan medium preview noncommercial source dataset, Piper Irina licensing unknown; готового лицензированного нейроголоса не объявлять. После установки обновлённой APK Accessibility снова может быть OFF. Перед голосовыми экспериментами тестировать STOP/распознавание/самопрослушивание.

**Версии**: signed v9 (историческая проверенная сохранённая копия); unsigned v10 `JarvisLab-4f0eaedf-v10-unsigned.apk` НЕ применять вместо v13; Lab v13 build по Codex (конечный), базовый stable versionCode 7, отдельный diagnosticsLab versionCode 12. Был промежуточный versionCode 8 и BUILD_REF unknown, исправлены до выпуска v13 — отчёт об этом не свидетельствует о доступной ссылке.

## ПРАВИЛА РАБОТЫ С ВЛАДЕЛЬЦЕМ

- Русский язык, прямой инженерный стиль; мат пользователя допустим. Не поддакивать, гипотезы проверять по коду/логам/тестам, не заявлять сделано без инструмента и подтверждения.
- На «го»/«продолжай» — работать до результата без новых вопросов по уже известным целям. Не отсылать «начинаю проверку» / «хочешь, я...» / промежуточные отчёты каждые 10–15 секунд. Не затягивать разбор готового отчёта на 5 минут без пользы.
- Факты маркировать **INSPECTED / IMPLEMENTED / TESTED / BUILT / DEVICE VERIFIED / UNVERIFIED**. Host PASS не равно BUILD и Android PASS. Закрывать задачи реальным кодом/артефактом, не анализом. Правило: «Проверка — не завершение. План — не реализация. Отчёт — не результат».
- Перед редактированием: читать AGENTS.md, DEVELOPMENT_RULES.md, current git status/HEAD, handoff, diff, проверять чужие commits. Нет локального checkout → не заявлять чистое дерево. Малые безопасные изменения, реальные тесты, commit если задача требует.
- **Не запускать GitHub Actions**, не делать force push/reset/merge/main без разрешения, не раскрывать secret/token/signing/owner hashes, не обходить Android security/STOP/permissions, не публиковать приватный repo. Не смешивать Jarvis Lab с NetworkClient, Bodycam Diagnostics, MLBB Fenrir.
- Codex (текущая настройка пользователя GPT-6.1 High) и Work использовать там, где в этом чате нельзя выполнить Android SDK/ADB/скачать Codex /workspace artifact. Лимиты Codex и время/сеть важны. У пользователя Android/ChatGPT часто не скачиваются старые файлы — создавать копируемый текст или реальную доступную ссылку.
- Документация/контекст из старых чатов не равны текущей ветке. Не терять техническую цель из-за аудитов, статусов и разговоров о проблемах инструментов.

## ЧИТАТЬ ДЛЯ ПРОДОЛЖЕНИЯ

`AGENTS.md`, `DEVELOPMENT_RULES.md`, `docs/JARVIS_LAB_PRODUCT_DIRECTION.md`, `docs/ARTIFACT_STORAGE_POLICY.md`, `docs/architecture/CG-05-RUNTIME-INTEGRATION-20261023.md`, `app/src/main/java/io/jarvis/mobile/agent/{AgentOrchestrator,AgentExecutionPolicy,CognitivePlanSource,ActionEngine,AndroidOperationAuthority}.kt`, `app/src/main/java/io/jarvis/mobile/agent/runtime/AgentRuntime.kt`, `app/src/lab/java/io/jarvis/mobile/agent/runtime/CognitiveRuntimeFeature.kt`, `tests/kotlin/CognitiveRuntimeIntegrationTest.kt`, `scripts/test_cognitive_runtime_integration.sh`, `lab-research/local-brain/README.md`, `research/weight_lab/COGNITIVE_CELL_INTEGRATION_CONTRACT.md`.

**Правило немедленного продолжения:** прежде всего доставить APK v13 с реальной проверенной ссылкой, затем провести первую Android-проверку на A52, а уже потом расширять Cognitive Core. Не считать эту ветку-документ доказательством наличия APK или автоматически перенесённым старым чатом.
