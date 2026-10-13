# CELL-06.4 Android Lab Adapter Gate

Отдельная тестовая APK: `io.jarvis.cell.adaptergate`, version 0.1-cell-06.4.
Не заменяет прежний runtime gate или Jarvis/Lab. Нет permissions, сети, services,
OwnerGate, voice/hearing, planner, Android action implementation или user data.
В root Jarvis Gradle/source sets не включена. Использует настоящий AndroidKeyStore
только своего UID и приватные тестовые файлы. Не включает память в Jarvis.

## На A52, без ADB

1. Установить gate и нажать «Запустить gate». Получить отдельный отчёт семи
   проверок; сохранить TXT через системный диалог.
2. Для **настоящей смены процесса** нажать «1. Подготовить восстановление».
   PREPARED — не PASS восстановления. Дождаться сохранения checkpoint.
3. Нажать «2. Закрыть тестовый процесс», подтвердить закрытие. Закрывается
   **только этот gate**, не Jarvis и не другое приложение; кнопка недоступна
   во время worker. Это явное пользовательское действие, не авто-kill.
4. Открыть gate снова из launcher, нажать «3. Проверить после перезапуска».
   Новый process token должен отличаться; прежняя encrypted запись должна
   читаться прежним ключом. В том же процессе результат NOT RUN, не PASS.
5. Сохранить второй TXT. «Очистить тестовый checkpoint» удаляет только этот
   тестовый ключ и каталог; обычный прогон не удаляет recovery checkpoint.

Нет обязательного SDK/ADB шага для пользователя. Перед новой prepare очистить
прежний checkpoint явно. Gate не перезаписывает его молча. Если prepare
оборвалась и остался ключ без marker, очистить только тестовый checkpoint
кнопкой в gate. Нет автоматической установки/удаления других приложений.

## Реальные Android сценарии, ещё NOT RUN в облаке

- Keystore → encrypted storage → Adapter → MemoryContract → historical query.
- Close → CLOSED; новый Adapter читает прежний файл с прежним ключом.
- OFF: ноль factory/storage accesses, нет создания ключа/файла.
- Storage IOException → UNAVAILABLE/UNKNOWN без исключения из adapter future.
- Потеря ключа → UNKNOWN, без нового ключа/перезаписи прежнего ciphertext.
- Повреждённый ciphertext → UNKNOWN, bytes не перезаписываются.
- Non-Lab package-name boundary → отсутствуют factory/key/file accesses.

Adapter получает лабораторную package-name строку в этой тестовой оболочке,
а не настоящий Jarvis Context. Это проверка его guard/Android backend, не proof
Lab startup/UID integration. Исторический результат не даёт permissions,
consent и не подтверждает текущее Android-состояние.

Четыре точных Git источника:
CELL a0f809a, Adapter dde9dfc, Contract 373bfc1, тестовый read bridge f367064.
Полные SHA закреплены в prepare_sources.py. Исходные компоненты не изменяются.
Новый backend — только тестовая Android factory на worker: создаёт ключ лишь
для нового тестового journal; при recovery/missing key создание запрещено.
Calls/futures имеют bounded timeout; Activity не хранится worker'ом, повторные
запуски сериализованы. Отчёт содержит только SHA/API/UTC/названия тестов/типы ошибок.
Нет ключей, ciphertext, process nonce, owner hashes или личных данных в отчёте.

## Сборка

```bash
source /workspace/.jarvis-tools/env.sh
CELL_GATE_BUILD_REF=$(git rev-parse HEAD) ./gradlew --no-daemon \
  -p cell-research/android-adapter-gate assembleDebug lintDebug
```

SDK37/JDK17/AGP9.4.1/Gradle9.6, существующий wrapper; без Actions/CI.
Compile/assemble/lint PASS не заменяет Android runtime PASS. В этой среде
adb devices пуст, emulator/system image/AVD отсутствуют, поэтому runtime BLOCKED.

## Осталось непроверенным

Все семь новых Android случаев и двухфазное восстановление до реального запуска.
Recovery проверяет контролируемую смерть собственного процесса **после**
подтверждённой записи. Не проверяет kill во время записи, reboot/power loss,
hardware-backed attestation, межпроцессные writers, erase очереди adapter,
TTL deadlines или production Jarvis. Методы ключей не вызываются на UI thread.
UI checkpointExists только проверяет наличие своего marker, не читает Keystore.
Сохранение прежней рабочей APK и память OFF в Jarvis остаются обязательными.
