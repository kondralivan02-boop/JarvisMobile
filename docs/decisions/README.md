# Decisions

> PACKAGE 01: навигационная копия от 2026-10-13.
> Источник: [`test/cell-06-5-process-recovery-gate-20261013` @ `5a195fbeb4e13e8bdbd8787ee11905b1f919e920`](https://github.com/kondralivan02-boop/JarvisMobile/blob/5a195fbeb4e13e8bdbd8787ee11905b1f919e920/docs/decisions/README.md). Исходник сохранён.
> Исходный шаблон ниже не подтверждает завершённую миграцию и не разрешает операции. DELETE запрещён; перенос, архивирование и MERGE требуют отдельного подтверждения. Добавляется только навигация.


This directory contains accepted technical decisions and rationale.

## Навигация в ветке каркаса

- [Входная точка агента](../../AGENT_START_HERE.md).
- [Реестр миграции: 50 кандидатов, PENDING APPROVAL](DOCUMENTATION_MIGRATION_REGISTRY_20261013.md) — источник списка и состояния согласования, не доказательство исполнения.
- [Первичная запись аудита](DOCUMENTATION_AUDIT_20261013.md) — историческая рамка; её DELETE-пункт не разрешает удаление.

## Исторические документы: достаточно ссылок

- [DOCUMENTATION_INVENTORY_20261013.md](https://github.com/kondralivan02-boop/JarvisMobile/blob/5a195fbeb4e13e8bdbd8787ee11905b1f919e920/docs/decisions/DOCUMENTATION_INVENTORY_20261013.md) — исторический источник, не инструкция к исполнению.
- [DOCUMENTATION_MIGRATION_MAP_20261013.md](https://github.com/kondralivan02-boop/JarvisMobile/blob/5a195fbeb4e13e8bdbd8787ee11905b1f919e920/docs/decisions/DOCUMENTATION_MIGRATION_MAP_20261013.md) — исторический источник, не инструкция к исполнению.
- [DOCUMENTATION_MIGRATION_CHECKLIST_20261013.md](https://github.com/kondralivan02-boop/JarvisMobile/blob/5a195fbeb4e13e8bdbd8787ee11905b1f919e920/docs/decisions/DOCUMENTATION_MIGRATION_CHECKLIST_20261013.md) — исторический источник, не инструкция к исполнению.
- [DOCUMENTATION_RESTRUCTURE_AUDIT_20261013.md](https://github.com/kondralivan02-boop/JarvisMobile/blob/5a195fbeb4e13e8bdbd8787ee11905b1f919e920/docs/decisions/DOCUMENTATION_RESTRUCTURE_AUDIT_20261013.md) — исторический источник, не инструкция к исполнению.

Эти четыре документа не копируются: предварительные группы и будущие операции точнее описаны в реестре. Checkbox и статусы исходников не подтверждают состояние текущей задачи. DELETE-правило старого checklist не применяется: удаление запрещено. Состояние runtime по этим навигационным документам не устанавливается.
