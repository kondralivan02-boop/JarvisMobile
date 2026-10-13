# Memory Contract Gate — исследовательская граница

Основа: Lab Memory Adapter `dde9dfc5a72bf3a21daac4cd58ad19c63e03e33c`.
Adapter и production не изменены. Контракт никуда не подключён.

`MemoryContract` — только чтение типизированной истории и подтверждения,
асинхронно. Не получает Context, executor, callbacks команд, OwnerGate, consent
или action API. Нет метода записи, запуска действий или выдачи разрешений.
UNKNOWN — default, а CONFIRMED_HISTORICAL — историческое утверждение, не текущее
состояние Android, не согласие и не подтверждение всей задачи.

`tests/MockJarvis.kt` — исключительно тестовая модель. Выполнение симулированных
команд определяется внешними authorization/consent/STOP, не данными памяти.
Опциональный просмотр истории отделён от выполнения и возвращает нейтральные
значения при OFF, отсутствии, exceptions, неверном ID или unavailable result.
Поздние результаты не запускают действий. Worker/backend здесь не реализован.

```bash
source /workspace/.jarvis-tools/env.sh
export PATH=/workspace/.jarvis-tools/kotlin-cli/kotlinc/bin:$PATH
bash cell-research/memory-contract-gate/test.sh
```

Это JVM boundary tests/mock, не Android и не проверка реального planner.
Read-only типы уменьшают набор возможностей, но сами не способны помешать
будущему ошибочному caller использовать историю как разрешение. Любой будущий
bridge к настоящему Jarvis потребует отдельного review и тестов call sites.
Тестовая модель не является доказательством сохранения production control flow.
Контракт не является security sandbox: произвольный код реализации в общем
процессе не изолируется одним Kotlin-интерфейсом. Здесь проверяется отсутствие
action/permission API и независимость тестового consumer, а не защита процесса
от злонамеренной библиотеки.

Не подключены: LabMemoryAdapter, AndroidKeyStore, UI, ledger, Android actions,
OwnerGate, voice/hearing, planner и память production Jarvis. APK не собирается.
Нет секретов, текста команд, аргументов Android actions или сети в контракте.
