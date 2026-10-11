# A52 Optimizer 0.6.9

Самостоятельное Android-приложение `org.a52.optimizer`, minSdk 26, targetSdk 34, compileSdk 35. Исходники 0.6.4 сохранены; основной JarvisMobile не используется и не изменяется.

## Использование Samsung A52 / Android 14

1. Установить debug APK. Совместимость с ранее установленной подписью не подтверждена: при конфликте не удалять данные автоматически.
2. Выбрать «Обычный разговор ChatGPT», нажать «Диагностика 90 секунд», открыть ChatGPT и вести разговор 90 секунд.
3. Вернуться, сохранить CSV через системный выбор файла.
4. Выбрать «AI-агент: инструменты и репозитории», повторить с сопоставимым зарядом, температурой и открытыми приложениями. CSV включает оба сеанса с отдельными UUID и метками сценария.
5. Сравнить available_bytes, threshold_bytes, low_memory, thermal_status, own_process_trim_level, timer_lateness_ms и промежутки elapsed_realtime_ms. События missed_slots_N показывают пропущенные интервалы.

Автоматической разгрузки/force-stop/очистки нет. Кнопка настроек только открывает системный список приложений и измеряет RAM до/после. Не останавливать ChatGPT, VPN, клавиатуру, лаунчер или системные службы.

## Измерения и ограничения

Служба shortService выполняет до 45 замеров на 0,2,...88 секунде; завершается по дедлайну 90 секунд. Работа и запись CSV идут на HandlerThread. При задержках пропущенные слоты не догоняются. START_NOT_STICKY исключает автоматическое повторение после убийства процесса. Stop завершает актуальный startId; поколения защищают новый запуск от запоздалого завершения старого.

Журнал measurements_v2.csv хранится локально, имеет заголовок, время UTC/epoch и монотонное время. Старый measurements.csv сохранён отдельно. Экспорт потоковый через Storage Access Framework без больших Binder payload и разрешения хранилища. Ошибки записи видны в интерфейсе. Отмена выбора файла ничего не удаляет.

Android API предоставляет общесистемные RAM/lowMemory/threshold и thermal status. own_process_trim_level относится только к A52 Optimizer. Это не CPU/RAM/FPS ChatGPT, не доказательство зависаний его интерфейса и не причинный анализ работы AI. Без wake lock Handler задерживается в глубоком сне; дедлайн проверяется при пробуждении. OEM может остановить службу; незавершённый сеанс виден по отсутствию финальной записи. Физический A52 ещё не тестировался.

Разрешения FOREGROUND_SERVICE и POST_NOTIFICATIONS. Нет INTERNET, root, shell, доступа к приложениям, аккаунтам или файлам пользователя. На Android 13+ перед запуском запрашивается POST_NOTIFICATIONS для кнопок уведомления; при отказе сеанс не запускается.

## Сборка и проверки

JDK 17, SDK platform35/build-tools35, Gradle8.9/AGP8.7.3. `./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest`; `bash test.sh` — автономные Java проверки расписания и CSV плюс структурные контракты безопасности. Структурные проверки не заменяют Android/device тесты. GitHub Actions не используются.

## 0.6.8 — notification marks and own-process metrics

Two notification actions: «Отметить лаг» writes `user_lag_mark` into the same session without resetting its deadline; «Остановить» ends sampling. On Android13+ notification permission is requested explicitly before starting; denial does not start an invisible session. No additional permissions beyond FOREGROUND_SERVICE and POST_NOTIFICATIONS; INTERNET remains absent.

`own_cpu_time_ms` is cumulative CPU time of this process, not ChatGPT CPU usage. `own_java_heap_bytes` is currently used Java heap, not total RAM/PSS. A manual lag mark records when the notification action reaches the service; it cannot precisely timestamp an earlier freeze or identify its cause.

New `measurements_v3.csv` has 15 columns. Streaming export combines preserved `measurements.csv`, `measurements_v2.csv`, `measurements_v3.csv`. Headers map by name; headerless legacy layouts of 8/10/13/15 columns are treated as prefixes of the documented schema. Missing CPU/heap/session/monotonic data stay blank; UTC may be derived from existing epoch time. Unknown columns/malformed rows cause an explicit export error, not silent data loss. Original logs are never modified. CSV test fixtures cover 10/13/15 and older 8-column rows.

90 seconds is the monotonic scheduling deadline, not a hard real-time guarantee: Android deep sleep, process termination and scheduling/I/O delays can defer callback execution. No wake lock or root is added. Test shortService, permission deny/allow, rapid start/stop/restart, marks at the deadline, screen off and CSV export on a real Samsung before claiming device verification.

## Анализ отметок (следующий этап, исходный код)

При возвращении в приложение автоматически сопоставляются события `user_lag_mark` из локального `measurements_v3.csv` с ближайшими измерениями той же сессии в окне ±10 секунд. В интерфейсе также есть кнопка «Анализ отметок зависания» для повторного просмотра. Показываются RAM и задержки таймера до/после, минимальная RAM и максимальная задержка в окне, признаки системного давления на память и умеренного нагрева. Анализ читает журнал, ничего не изменяет и не требует новых разрешений.

Событие фиксирует время обработки нажатия, не момент начала зависания. CPU/heap и таймер относятся к A52 Optimizer, а не ChatGPT. Отсутствие аномалий не доказывает отсутствие зависаний ChatGPT. JVM-тесты анализа выполняются `bash tests/run_lag_test.sh`; Android-сборка и проверка на устройстве необходимы отдельно.

## 0.6.9
LagCorrelation анализирует только текущий v3-журнал, сопоставляет отметки с образцами той же сессии в пределах ±10 секунд. Недоступный тепловой статус означает н/д, не отсутствие нагрева. Анализ не доказывает причину зависания ChatGPT. VersionCode13; предыдущие APK и журналы сохраняются.
