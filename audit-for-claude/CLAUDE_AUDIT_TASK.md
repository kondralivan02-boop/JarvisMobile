# CLAUDE — НЕЗАВИСИМЫЙ АУДИТ JARVIS LAB
Ты независимый технический архитектор, не повторяй рекомендации ChatGPT или Grok по инерции. У тебя есть весь исходный код в этом архиве. Основной исходный commit: 43263c0564580458cbe036a9db212bb20450f6da; изменения в этой ветке ограничены документацией для аудита.

ЦЕЛЬ: определить минимальную, безопасную и быструю архитектуру интеграции собственных обученных нейросетевых весов в УЖЕ СУЩУЮЩИЙ агент Jarvis Lab. Целевое устройство Samsung Galaxy A52, Android 14, 4 GB RAM. Не предлагай переписывание всего агента или создание множества новых модулей без доказанной необходимости. Никаких изменений кода или CI.

Внимательно изучи:
- AGENTS.md, DEVELOPMENT_RULES.md, CODEX_HANDOFF.md, docs/JARVIS_LAB_PRODUCT_DIRECTION.md, docs/MASTER_ARCHITECTURE_BASELINE_20261016.md, docs/architecture/ADR-002-COGNITIVE-GOAL-ENGINE-20261017.md.
- app/src/main/java/io/jarvis/mobile/agent/ (43 типизированных Action, AgentOrchestrator, ActionEngine, OwnerGate/AndroidOperationAuthority, cancellation, confirmation, safety).
- app/src/main/java/io/jarvis/mobile/agent/runtime/ (AgentRuntime, TaskFlowCoordinator, TaskEvidenceLedger, CompletionVerifier).
- app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/ (GoalReasoningCore, CognitiveStepHandoff, FakeWorldReasoningCycle, Android volume observations).
- cell-contract/ и app/src/lab/java/io/jarvis/mobile/cell/ (CELL, ControlledMemoryBridge, confirmation, revocation).
- app/src/lab/java/io/jarvis/mobile/localbrain/, lab-research/local-brain/ (v0/v1/v2, обученные INT8 веса, Shadow Mode и ограничения безопасности).
- hearing/, voice/, Accessibility, уведомления, MediaProjection, OpenAI client, diagnostics, UI и все остальные реальные компоненты.
- ВАЖНО: два добавленных файла audit-for-claude/research/COGNITIVE_ATTENTION_CONTRACT.md и COGNITIVE-CELL-ISOLATED-READONLY-20261017.md первоначально лежат в отдельный экспериментальных ветках. Их статус DESIGN/ISOLATED, не выдавай их за включённый runtime.

ОСОБЕННОЕ ВНИМАНИЕ: историческая идея нейроноподобной связи — адресная передача событий, выборочное внимание, минимальная активация тяжёлых моделей, feedback после действия, отсутствие длинного конвейера из нейросетей. Cognitive Core — существующий механизм логического планирования, не выбрасывать и не дублировать. Neural weights — инструмент интерпретации языка/целей, не новый исполнитель. CELL — подтверждённая память, не разрешения и не текущий экран.

ПРОВЕРЬ:
1. Фактическую карту связей и области ответственности, а не только названия файлов.
2. Где Cognitive Core ещё изолирован, где живой агент зависит от OpenAI, где отсутствуют достоверные наблюдения.
3. Минимальный нейроинтерфейс между моделью и Cognitive Core, без второго AgentRuntime/ActionEngine.
4. Возможность повторного использования 43 существующих Android Action как типизированного пространства действий.
5. Где лучше применять единый инференс, где fast-path без модели, как использовать CELL по требованию.
6. Риск повторной загрузки модели на каждую команду, гонок STOP, lifecycle и памяти.
7. Альтернативы: дообучение текущего residual MLP, компактная CNN/GRU, маленький Transformer, либо другой доказуемо более подходящий подход; не выбирай архитектуру по моде.
8. Минимум два реально разных варианта интеграции с перечислением точных существующих файлов, рисков и мер безопасности.
9. Тесты до глобального обучения: независимые речевые данные, ASR, отказ на опасных фразах, parity, JVM, assembleLab, device test, время/CPU/RAM/батарея.
10. Допускается конструктивно возразить и владельцу, и ChatGPT.

ОБЯЗАТЕЛЬНО: OwnerGate, AndroidOperationAuthority, STOP, cancellation epoch, native confirmation, genuine execution evidence неприкосновенны; никакого исполнения по доверию к ответу модели. GitHub Actions не запускать. Секреты не выводить.

ФОРМАТ: Verified from source / Design only / Missing / Competing designs / Best recommendation / Minimal file changes / Test gates / Risks. Числа задержки, размера и энергопотребления без измерения укажи как гипотезы. Не меняй исходники.