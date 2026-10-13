# CELL-06.3 Lab Integration Harness

Изолированный JVM путь: существующий MockJarvis → MemoryContract → тестовый
AdapterMemoryContract → существующий LabMemoryAdapter → настоящий CELL
ExperienceJournal / AtomicPrivateFileJournal, host AES-GCM и временный диск.

Read-only MemoryContract не расширяется. Подтверждённое typed событие записывает
отдельный test producer через Adapter; MockJarvis получает только read interface,
не writer. Это seed проверенного receipt, не вызов Android-действия. Текст модели
и история не создают receipt. Данные истории не доказывают текущее состояние,
не разрешают действие и не заменяют внешний consent/authorization.

Исходные компоненты берутся напрямую из неизменённых Git blob:
- Contract/Mock `373bfc1b86ec22b64f45dce371b6cc9dc4783fab`;
- Adapter `dde9dfc5a72bf3a21daac4cd58ad19c63e03e33c`;
- CELL storage `a0f809afad99e8a3098df7eda86985d0afedca03`.

```bash
source /workspace/.jarvis-tools/env.sh
export PATH=/workspace/.jarvis-tools/kotlin-cli/kotlinc/bin:$PATH
bash cell-research/lab-integration-harness/test.sh
```

Тесты: verified write/disk/reopen/query; empty→UNKNOWN; OFF→zero factory/IO;
storage failure→agent continues; history не даёт authority/consent/dispatch;
повреждённый ciphertext; unconfirmed rejection; non-Lab; delayed query после STOP.
IO ошибки инъецируются в файловую обёртку, а повреждение ciphertext выполняется
на настоящем зашифрованном journal. Временные файлы удаляются после тестов.
Host key — открытая тестовая fixture, не AndroidKeyStore и не секрет владельца.

Не изменены/подключены production Jarvis, OwnerGate, voice/hearing, planner,
Android actions, APK, исходные adapter/contract/runtime gate. Bridge существует
только в tests и не добавлен в Android source sets. Старые gate tests не повторяются.
Это не Android runtime, не подтверждение реальных действий, не security sandbox
и не доказательство безопасности будущего production consumer. Не проверены
AndroidKeyStore нового пути, реальный Jarvis call site, device lifecycle,
межпроцессность, crash durability и согласованное удаление с очередью adapter.
