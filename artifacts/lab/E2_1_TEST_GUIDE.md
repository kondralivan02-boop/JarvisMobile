# Э2.1 — проверка на Samsung A52 (одна автоматическая)

**APK:** `io.jarvis.mobile.diagnostics.lab`, versionCode **12**  
**DEVICE VERIFIED:** внешний вердикт владельца (не строка автопрогона)  
**Цель:** исправления Э2 — existing-task observe, verifySeen, synthetic world, реальные окна гонок

## Установка

1. Установите diagnosticsLab APK versionCode 12 (рядом с Lab, не обновляет `io.jarvis.mobile.lab`).
2. Откройте «Jarvis Lab — когнитивная диагностика».

## Один автоматический прогон

1. Нажмите **«Э2.1 SHADOW (авто)»**.
2. Дождитесь `verdict=PASS` или `INCONCLUSIVE` (если окно гонки не достигнуто — это честный результат, не PASS).
3. Нажмите **«Скопировать полный отчёт»**.

Ожидаемые маркеры:

- `androidDispatchCount=0`
- `ON_existing_task_verified_dispatch0` / VerifiedSeen + `SYNTHETIC_DIAGNOSTIC`
- `STOP_during_reasoning_window` и `cancel_during_transfer_window`: `windowHit=true` + Rejected, иначе `INCONCLUSIVE`
- `legacy_fixed_id_alias_rejected` PASS
- `mock_ActionEngine_refuses_without_authority` с attempts≥2
- `buildRef=` = SHA сборки
- `device_scope_note:` поясняет, что DEVICE VERIFIED — не результат автопрогона

## Чего прогон НЕ проверяет

Hearing Engine, живой ActionEngine/OwnerGate на устройстве, батарею, production live-интеграцию.
