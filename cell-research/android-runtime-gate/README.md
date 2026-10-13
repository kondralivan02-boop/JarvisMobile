# CELL-05.9 Runtime Gate для пользователя

Отдельная безопасная тестовая APK с applicationId `io.jarvis.cell.runtimegate`,
версией `0.1-cell-05.9` / versionCode 2. Она не заменяет Jarvis/Lab и не включает
память в Жарвисе. Нет сетевых, микрофонных, Accessibility или других permissions.

## На Samsung A52 — без ADB/SDK

1. Скачать подписанную APK, разрешить установку из выбранного браузера и установить.
2. Открыть «CELL Runtime Gate», нажать «Запустить тест» и дождаться PASS/FAIL.
3. Прочитать каждый результат и нажать «Сохранить отчёт TXT». Выбрать локальный
   каталог в системном диалоге. Тест сам ничего не отправляет.

До первого запуска статус NOT RUN. Тесты выполняются вне UI thread; повторный
запуск блокируется, пока работает предыдущий. Поворот/сворачивание Activity не
создаёт второй worker. При завершении процесса Android тест не считается
завершённым: после повторного открытия виден только прежний полный отчёт с датой.
Новый запуск нужен для нового результата. Автоматического продолжения нет.

Отчёт хранится в приватных файлах этого приложения и содержит время UTC, API,
фиксированные source SHA, PASS/FAIL и тип исключения. Без ключей, ciphertext,
речи, Android IDs, owner binding, аккаунтов и пользовательских данных.
Тестовые файлы, prefs и ключи очищаются после каждого сценария; ошибка очистки
является FAIL. Удаление отчёта/приложения не требуется для тестирования.

## Семь сценариев — настоящий Android API

1. Создание неэкспортируемого AndroidKeyStore AES-256-GCM ключа с randomized IV;
   запись, повторное открытие ключа/журнала и чтение тестовой записи.
2. Повреждённый ciphertext отвергается, не перезаписывается observer'ом.
3. Удалённый ключ: фабрика создаёт новый, старый ciphertext остаётся недоступен;
   новая запись отклоняется без молчаливой подмены старой истории.
4. OFF по умолчанию: настоящие factory/runtime не создают ключ и журнал.
5. Non-Lab guard: отказ до preferences/key/file доступа.
6. ON → write → OFF → erase → ON: in-flight write и очередь, delete barrier,
   отсутствие прежних записей после удаления, сохранение только новой записи.
7. Закрытый writer не принимает запись и не подтверждает удаление.

Один `CellRuntimeSuite` используется UI и optional instrumentation runner.
CELL источники: `a0f809afad99e8a3098df7eda86985d0afedca03`;
Jarvis ledger/types: `3b6f51bc741634633671c57396d73cdcd5c52de2`.
`prepare_sources.py` получает точные Git blobs только в этот изолированный
тестовый Gradle project. Production `app/`, root Gradle/source sets неизменны.
В тестовой APK нет ActionEngine, voice/hearing или выполнения Android actions.

Для проверки factory используется ContextWrapper с Lab package name, однако
Keystore UID, файлы и preferences принадлежат **тестовому приложению**, не Lab.
Это проверка guard/control flow на Android; не доказательство реальной Lab
startup-интеграции или владения ресурсами в установленном Jarvis.

## Для разработчика

```bash
source /workspace/.jarvis-tools/env.sh
CELL_GATE_BUILD_REF=$(git rev-parse HEAD) ./gradlew --no-daemon \
  -p cell-research/android-runtime-gate assembleDebug lintDebug compileDebugAndroidTestKotlin
```

JDK17, SDK android-37.0, AGP9.4.1, Gradle9.6. Используется существующий wrapper,
без Actions/платного CI и без owner variables. APK имеет отдельную подпись debug
и отдельный applicationId; совместимость с owner-bound Lab не требуется.

Optional автоматизация, только с явно указанным тестовым устройством:
`bash scripts/preflight_cell_android_runtime_tests.sh --run SERIAL`.
Пользователю ADB не нужен; UI запускает ту же suite напрямую.

## Границы результата

Успешные compile/assemble/lint означают, что тестовая инфраструктура собрана.
AndroidKeyStore и семь сценариев до запуска APK на Android — **NOT RUN**.
Нет проверки process death, hardware-backed attestation, второго writer/process,
защиты от replay, безопасного NAND erase, удаления при повторном открытии
изначально OFF facade или всей интеграции Jarvis. Память Jarvis остаётся OFF.
Сохранённая рабочая APK 2731cb8 не пересобирается и не заменяется.
