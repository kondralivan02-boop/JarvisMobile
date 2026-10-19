# Э2 — проверка на Samsung A52 (одна автоматическая)

**APK:** `io.jarvis.mobile.diagnostics.lab`, versionCode **11**  
**DEVICE VERIFIED:** NO до фактического запуска владельцем  
**Цель:** подтвердить read-only Cognitive Shadow у AgentRuntime без Android dispatch

## Установка

1. Установите diagnosticsLab APK (не обновляет обычный Jarvis Lab).
2. Откройте «Jarvis Lab — когнитивная диагностика».

## Один автоматический прогон

1. Нажмите **«Э2 SHADOW (авто)»**.
2. Дождитесь отчёта `verdict=PASS` (или FAIL с именами проб).
3. Нажмите **«Скопировать полный отчёт»** и сохраните текст.

Ожидаемые маркеры в отчёте:

- `verdict=PASS`
- `androidDispatchCount=0`
- `offObserveCount=0` (режим OFF не вызывает адаптер)
- пробы PASS: `OFF_default_disabled`, `ON_owned_volume_seen_dispatch0`, `NON_USER_ORIGIN_rejected`, `STOP_before_observe`, `unowned_direct_propose_blocked`, `race_stop_during_reasoning`, `OFF_vs_ON_resource_compare`
- `buildRef=` = SHA коммита сборки (должен совпасть с веткой)

## Чего этот прогон НЕ проверяет

- Реальный Hearing Engine / голос
- Живой Android dispatch через ActionEngine
- OwnerGate / реальные разрешения устройства
- Расход батареи

## Кнопка копирования

«Скопировать полный отчёт» всегда доступна и включает заголовок устройства, `buildRef`, блок Э2 Shadow (если прогон был), сценарии и Memory/Stress при наличии.
