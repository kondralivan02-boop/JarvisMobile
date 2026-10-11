# 0.6.5 — Codex

Подтверждённые дефекты 0.6.4: окончание после 45-го замера на 88 секунде; устаревший startId при stop; метрики и CSV на main; экспорт до 2MB через Binder; устаревшая версия UI; недействующее имя FOREGROUND_SERVICE_SHORT_SERVICE permission.

Исправления: deadline90, worker и поколение запуска, потоковый SAF CSV, явные сценарии, RAM pressure/own trim и монотонные временные метки, состояние/ошибки службы. Новых опасных действий нет.

Автономный тест сначала FAIL (SamplingPlan отсутствовал); после реализации 62 проверки PASS. Итоговые Android lint/build/signature результаты записаны в dist/BUILD_INFO.txt после фактического выполнения.

Не проверены: устройство A52, OEM background management, экран off/deep sleep, быстрый start/stop/start на Android, экспорт через конкретные document providers, совместимость со старой подписью, фактический ChatGPT workload. Root не нужен. Утверждения об исправлении зависаний ChatGPT не делаются.

## 0.6.8

Added POST_NOTIFICATIONS flow, immutable notification stop/mark actions, CPU time/Java heap columns and non-destructive streaming CSV compatibility. Separate deadline callback; mark does not increment generation or restart sampling. shortService timeout accepts action startIds without confusing them with a new session. VersionCode12 enables upgrade from code11 when signing certificate matches. Changes remain isolated to A52Optimizer/.

Test-first CSV attempt failed because CsvCompat.java was absent, then 19/19 passed after implementation. Physical Samsung and previous user-installed certificate are unavailable; upgrade compatibility can only be checked against the published 0.6.5 APK.

## 0.6.9
Проверен анализ отметок из ef4133613d91771ec3edd22c24071c61a769deb1. Регрессия unknown thermal сначала FAIL (case14); исправлено ложное «нагрев: нет» при отсутствии thermal API. Сборка и подпись фиксируются в dist/BUILD_INFO-0.6.9.txt. Физический A52 не доступен.
