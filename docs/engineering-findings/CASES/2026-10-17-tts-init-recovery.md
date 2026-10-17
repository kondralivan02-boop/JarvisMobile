# EF-001: зависание цикла прослушивания после ошибки инициализации TTS

**Статус:** внутренний черновик; внешняя передача не разрешена. Дата: 2026-10-17.

## Суть

В Android-сервисе голосового режима `VoiceForegroundService` обработчик `onInit` может получить ошибку инициализации Text-to-Speech (TTS). В старом пути `speak()` после такой ошибки всё ещё помещал новый ответ в `pendingSpeech`, ожидая будущей успешной инициализации. При уже завершившейся с ошибкой инициализации такого события не будет; планировщик прослушивания блокирует запуск при наличии `pendingSpeech`. Это **подтверждённый по коду путь зависания**, а не записанный сбой на телефоне.

## Исправление

Коммит [730000f0aad85d3c5062e679a04251d41528e645](https://github.com/kondralivan02-boop/JarvisMobile/commit/730000f0aad85d3c5062e679a04251d41528e645) добавил флаг завершившейся ошибкой инициализации TTS. Пока инициализация ещё идёт, ответ по-прежнему ожидает её завершения. После окончательной ошибки `speak()` больше не создаёт недостижимый `pendingSpeech`, а запрашивает повторное прослушивание с задержкой 500 мс. Проверка `shuttingDown` предшествует обновлению флага.

Исходники, прочитанные на закреплённом SHA:
- `app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt`, методы `onInit` и `speak`;
- `scripts/validate_voice_lifecycle.py`;
- `docs/diagnostics/LAB-TTS-INIT-FAILURE-20261017.md`.

## Доказательства и ограничения

| Проверка | Результат | Источник |
| --- | --- | --- |
| Просмотр исходников и diff коммита | SOURCE VERIFIED: флаг и альтернативный путь повторного слушания присутствуют | Прямое чтение GitHub по SHA |
| `python -X utf8 scripts/validate_voice_lifecycle.py` | TEST REPORTED: FAIL до исправления, PASS после | Диагностический handoff; в этой работе повторно не запускался |
| 32 Python-валидатора | TEST REPORTED: 29 PASS, 2 FAIL, 1 BLOCKED | Диагностический handoff |
| `validate_ui_contract.py` | TEST REPORTED: FAIL, проблема присутствовала в базовом коде | Диагностический handoff |
| `validate_agent_truthfulness.py` | TEST REPORTED: FAIL, проблема присутствовала в базовом коде | Диагностический handoff |
| `validate_build_doctor.py` | BLOCKED: отсутствовал Bash | Диагностический handoff |
| Host/JVM TTS init regression | BUILD-HANDOFF REPORTED: 11 PASS на методах с Android-заглушками; baseline reproduces FAIL | [Опубликованный артефакт-манифест](https://github.com/kondralivan02-boop/JarvisMobile/blob/artifact/lab-tts-init-730000f/downloads/JarvisLab-owner-tts-init-730000f.json) |
| SpeechTurnRecoveryGate | BUILD-HANDOFF REPORTED: 16 PASS | Тот же манифест |
| Android assembleLab | BUILD-HANDOFF REPORTED: BUILD SUCCESSFUL; APK существует в приватном GitHub | Тот же манифест + объект дерева GitHub |
| Android lintLab | BUILD-HANDOFF REPORTED: 0 ошибок, 33 предупреждения | Тот же манифест |
| Samsung Galaxy A52 | НЕ ПРОВЕРЕНО | Нет теста нового APK на устройстве |

Нельзя трактовать успешный исходный контракт как доказательство работы Android SpeechRecognizer, отсутствия гонок callback или корректности поведения на Samsung. Также не доказано, что изменения исправляют все причины ошибок распознавания.

## Обновление доказательств: опубликованный Lab APK (2026-10-17)

В отдельной ветке `artifact/lab-tts-init-730000f` опубликованы:
- [Манифест сборки](https://github.com/kondralivan02-boop/JarvisMobile/blob/artifact/lab-tts-init-730000f/downloads/JarvisLab-owner-tts-init-730000f.json), содержащий результаты сборки и тестов **из отчёта исполнителя**, а не повторных запусков в этой документационной работе.
- `downloads/JarvisLab-owner-tts-init-730000f.apk`, размер **53 121 031 байт**, SHA-256 **cb6032c7c4f7bb4c63309b9e24e78bfcfcc30485857e7701b3cc6b8efc92e852** согласно опубликованным манифесту и `.sha256`.
- GitHub подтвердил наличие файла и размер в Git tree. Его **байты и SHA-256 не пересчитывались в этой сессии**; манифест сообщает об обратном скачивании и совпадении байтов в окружении сборки.
- Пакет `io.jarvis.mobile.lab`, версия `0.7.0-dev-lab` / versionCode 7, заявленная v2 подпись PASS и LOCKED OwnerGate.
- 15 обязательных статических валидаторов и штатные JVM-наборы: PASS по манифесту; два известных валидатора `validate_ui_contract.py` и `validate_agent_truthfulness.py` остаются FAIL. Общий результат не является полным PASS.

**DEVICE TEST NOT RUN:** наличие APK не означает, что исправление уже подтвердилось на Samsung Galaxy A52. Этот результат нельзя автоматически переносить на другие телефоны или платформы.

## Дальнейший эксперимент

APK уже создан по опубликованному build-mанифесту. Следующий шаг: на Samsung A52 проверить последовательность: отказ инициализации TTS, последующий ответ, повторное распознавание, несколько циклов запуска/остановки и STOP. Записать фактическое наблюдение, не собирая личную речь и секреты. Только после этого повысить статус до DEVICE VERIFIED.

## Первое устройство: пассивная диагностика 2026-10-17 16:57:44

**DEVICE OBSERVED (USER-SUPPLIED REPORT), не DEVICE VERIFIED для конкретного TTS-фикса.** Пользователь передал текст диагностического отчёта `JARVIS RUNTIME SELF-TEST` с устройства Android 14 / SDK 34, приложения `0.7.0-dev-lab`, `build=730000f0aad85d3c5062e679a04251d41528e645`. Само устройство и исходный файл журнала в этой документационной сессии недоступны; значения ниже являются наблюдениями из предоставленного отчёта.

- `security=LOCKED`, `OwnerGate=AUTHORIZED`; RECORD_AUDIO, Accessibility и NotificationListener: PASS. ScreenCaptureService: BLOCKED до нового согласия MediaProjection; это ожидаемая граница разрешений.
- Hearing: `local_enabled=true`, `turns=1171`, `errors=0`, `decode_ms=435`, `samples=89600`. Эти счётчики **не измеряют** правильность распознавания, false-wake rate или автономность всей агентной системы.
- Voice telemetry: `success=1012`, `errors=60`, из них `ERROR_NO_MATCH(7)=56`. Доля ошибок среди этих счётчиков ~5.6%; точность распознавания по ним неизвестна.
- Startup: `tap_to_listening_ms=5813`, `asr_ready_ms=5590`, `microphone_started_ms=5685`. Это один измеренный startup-снимок, а не распределение задержек.
- Task 1: CLOUD / RETURNED_UNVERIFIED, 4665 мс, 0 действий; task 2: CLOUD / RETURNED_UNVERIFIED, 8789 мс, 1 действие STATE_CONFIRMED, но общий результат задачи не подтверждён; task 3: LOCAL / STATE_CONFIRMED, 322 мс. Сравнение локального и облачного времени не является бенчмарком из-за `n=1` и `n=2`.
- Voice mode `running=false` в момент диагностики. Отчёт пассивный; `STT_RESULT` означает непустой результат, не корректную транскрипцию.
- `Agent failure trace`: `OpenAiRequestAfterRefreshException <- InterruptedIOException`; причина прерывания не подтверждена.
- **TTS-init failure НЕ ВОСПРОИЗВЕДЁН в отчёте.** Поэтому подтверждён запуск APK на Android, но исправление конкретного terminal TTS failure остаётся непроверенным на устройстве.

Следующая проверка: воспроизводимый тест ошибки TTS init и последующего восстановления прослушивания, плюс повторные измерения cold/warm startup и независимая проверка результата облачных действий. Не хранить голосовые транскрипты или личные данные.

## Инженерный вывод

Конечное состояние асинхронной подсистемы должно явно учитываться при постановке отложенной работы. Иначе очередь ожидания может заблокировать восстановление другого жизненного цикла. Это вывод из конкретного source-level случая, не заявка на новую универсальную технологию.
