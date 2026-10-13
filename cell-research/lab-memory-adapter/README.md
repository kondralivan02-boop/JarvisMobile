# Изолированный Lab Memory Adapter

Исследовательский код вне Android source sets и вне исполнения Jarvis.
CELL journal закреплён на `a0f809afad99e8a3098df7eda86985d0afedca03`.
Переданный пользователем CELL-05.9 Android runtime PASS относится к предыдущему
gate; adapter отдельно проверяется JVM-тестами и ещё не проверен на Android.

Три асинхронные операции:
- `writeVerified(event)` принимает только typed `STATE_CONFIRMED` receipt;
- `readVerified(limit)` возвращает до 128 подтверждённых исторических событий;
- `confirmationStatus(eventId)` возвращает `CONFIRMED_HISTORICAL` / `UNKNOWN`.

Нет planner/model retrieval, разрешения/повторения Android actions, hooks в
ledger, OwnerGate, voice/hearing, UI, транспорта, новых permissions или APK.
Существующая пользовательская runtime-gate APK не меняется и не пересобирается.
Эти события не доказывают текущее состояние устройства и не подтверждают
завершение всей многошаговой команды. Тип события не является криптографическим
доказательством происхождения: будущий caller должен передавать только receipt,
принятый существующим AcceptedReceiptBridge, а не создаваемое моделью событие.

## Fail-safe и владение

Default OFF: factory/journal не вызываются, worker не запускается. Только точное
`io.jarvis.mobile.lab` допускается; packageName должен поступать из доверенного
Android Context при будущей интеграции. Переданная строка сама не является
OwnerGate и не даёт права Android actions. Не-Lab не читает даже feature flag.

Ошибки flag -> OFF; отсутствующий/ошибочный backend -> UNAVAILABLE; полная
очередь -> BUSY; close -> CLOSED. Значения нейтральны: NOT_STORED, пустой список,
UNKNOWN. Exception памяти не становится результатом Android-команды.

Factory и IO выполняются на единственном daemon worker с очередью 16
(настраиваемо 1..64). Память следует создавать лениво, с частным journal и
AndroidKeyStore, только на этом worker; пока Android factory НЕ подключена.
Feature flag обязан быть дешёвым неблокирующим чтением. Не ждать future на
UI/voice/action thread и не связывать выполнение команды с завершением записи.

OFF/close повторно проверяются после ожидания очереди и factory. У уже начавшейся
операции IO нет принудительной отмены: она может закончиться после переключения.
`close` не блокирует; queued requests получают CLOSED. Один экземпляр владеет
одним journal; второй writer/process, внешнее erase и управление очередью
должны быть исключены при будущей интеграции. API удаления намеренно не добавлен
в этот этап. Для него потребуется общий lifecycle coordinator с CELL-05.9 erase
barrier; нельзя запускать прямой erase параллельно adapter-записи.

Journal остаётся encrypted, bounded и с lazy TTL. OFF не удаляет историю и не
обещает secure NAND erase. Нет логов с текстом пользователя, tokens, ключами,
аргументами действий или owner hashes. Типизированная схема ограничена
flashlight/volume, timestamp, IDs, route, evidence и buildRef.

## Проверка

```bash
source /workspace/.jarvis-tools/env.sh
export PATH=/workspace/.jarvis-tools/kotlin-cli/kotlinc/bin:$PATH
bash cell-research/lab-memory-adapter/test.sh
```

Тест использует точный CELL journal, host AES-GCM и fake storage. Это не
AndroidKeyStore/runtime PASS. Проверки охватывают подтверждённое событие,
отклонение остальных evidence до factory, OFF/non-Lab, исключения, отсутствие
backend, UNKNOWN, bounded queue, recheck OFF, close, worker/factory ownership.
