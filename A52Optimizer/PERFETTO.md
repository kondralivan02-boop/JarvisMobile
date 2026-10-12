# Perfetto: диагностика CPU, GPU и FrameTimeline на Samsung A52

Это отдельная утилита для компьютера, НЕ APK. Она не требует root/Shizuku и не меняет установленный A52 Optimizer 0.6.9. Используется только ADB по USB и Python 3.

## Три сценария

Запусти из каталога A52Optimizer:

    python tools/perfetto_capture.py --scenario idle --seconds 12
    python tools/perfetto_capture.py --scenario reply --seconds 12
    python tools/perfetto_capture.py --scenario editor --seconds 12

После Enter на компьютере воспроизведи на телефоне соответствующий сценарий: бездействие экрана, появление ответа ChatGPT или открытие редактора. Повтори тесты несколько раз на одинаковой яркости, частоте и заряде. Если подключено несколько устройств, укажи --serial SERIAL. Если пишет unauthorized, подтверди запрос USB-отладки на телефоне.

Скрипт пишет трассы в локальный каталог frame_results, не выгружает их в сеть и удаляет только собственный временный файл трассы на телефоне. JSON-файл содержит метаданные захвата. Входной набор Perfetto ограничен FrameTimeline (Android 12+), sched_switch, sched_wakeup, cpu_frequency и atrace gfx/view/wm/input для ChatGPT. При ошибке драйвера или ограничениях OEM вернётся ошибка; успешный захват ещё не доказывает наличие событий FrameTimeline внутри трассы.

Для отдельного сравнения HWUI кадров:

    python tools/frame_probe.py capture --seconds 10 --hz 90

## Анализ результатов

Открой результат .perfetto-trace локально в https://ui.perfetto.dev. Найди процесс com.openai.chatgpt, Expected/Actual FrameTimeline, SurfaceFlinger, RenderThread и UI thread. Наблюдай задержки перед vsync, категорию jank и активность CPU-потоков. GPU counters могут отсутствовать. Даже FrameTimeline не гарантирует однозначного вывода о загрузке GPU.

Трасса может включать информацию о других работающих приложениях. НЕ публикуй системную трассу в публичном GitHub. Веб-интерфейс Perfetto анализирует файл локально; не используй функции публикации. APK 0.6.9, CSV и ветка main не затрагиваются.

Без ПК: на Android 14 можно попробовать системную опцию разработчика «Трассировка системы». Она может не записывать FrameTimeline; доступность зависит от One UI.

Тесты без телефона:

    python3 -m unittest discover -s tests -p test_perfetto_capture.py -v

Источники: https://perfetto.dev/docs/data-sources/frametimeline и https://perfetto.dev/docs/learning-more/android и https://perfetto.dev/docs/reference/perfetto-cli .

## Source verification (2026-10-12)

Official upstream references inspected:
- https://github.com/google/perfetto/blob/main/docs/data-sources/frametimeline.md — FrameTimeline requires Android12+.
- https://github.com/google/perfetto/blob/main/protos/perfetto/config/ftrace/ftrace_config.proto — repeated-string ftrace_events, atrace_categories, atrace_apps.

Android14 is within the documented version range. Kernel sched/power events and atrace category availability still depend on OEM/user-build permissions; this has not been checked on Samsung. Upstream documentation webpage returned HTTP403; its official GitHub markdown was read instead. No hidden APIs/root or automatic system repair are introduced. A trace file's size does not prove that FrameTimeline packets were emitted; inspect actual tracks before declaring capture verified.

Cleanup failures are warnings and do not replace the original capture/export error. Remote cleanup and partial local cleanup are best-effort; errors name the residual path. Successful trace data is retained if writing JSON metadata fails. Offline tests use fake ADB only.
