# CELL-06.5 Process Death / Recovery Gate

Изолированная тестовая APK `io.jarvis.cell.adaptergate`, versionCode 3,
versionName `0.3-cell-06.5-ui`. Обновляет только предыдущий тестовый gate, не Jarvis.
Предыдущие APK сохраняются отдельными файлами. Production, OwnerGate,
voice/hearing, planner и Android action execution не подключены/изменены.
Никаких permissions, сети, services, owner hashes или пользовательских данных.

## Два Android-прогона без ADB

1. Раздел «Обычное восстановление»: «Подготовить обычное восстановление»,
   записать baseline, дождаться PREPARED.
2. «2. Закрыть тестовый процесс»: явное подтверждение закрывает только gate.
3. Открыть gate из launcher, «3. Проверить после перезапуска», сохранить TXT.
4. Очистить только тестовый checkpoint кнопкой.
5. Раздел «Прерванная запись»: кнопка «Тест прерванной записи».
   Baseline уже committed, следующая
   запись paused после flush encrypted `.tmp`, до atomic rename. Дождаться
   PREPARED, затем закрыть процесс кнопкой, снова открыть и проверить.
6. Сохранить второй TXT и очистить тестовый checkpoint.

PREPARED не является PASS. В том же процессе verify возвращает NOT RUN:
пересоздание Activity не доказывает process death. Случайный process token
создаётся заново в новом процессе; checkpoint хранит предыдущий token.
Весь экран прокручивается, включая кнопки и разделы, а не только отчёт.
Report не содержит token, ключи, ciphertext или user data. Не включать память
в Jarvis. ADB/SDK пользователю не нужен. Запись/keys/inference не на UI thread.

## Проверяемые инварианты

- Acknowledged baseline write → иной процесс → read прежним Keystore ключом.
- Interrupted pre-rename write не заменяет baseline; candidate UNKNOWN.
- Три reopen и повторные одинаковые receipts оставляют ровно одну запись,
  committed bytes не меняются.
- OFF после recovery: UNKNOWN, zero adapter factory/storage accesses.
- На изолированной копии прежнего ciphertext с отсутствующим key alias:
  UNAVAILABLE/UNKNOWN, ключ не создаётся, ciphertext не перезаписывается.
  Основной checkpoint/key не удаляется этим negative test.

Фаза interrupted подтверждает наличие TEST pause marker и encrypted orphan tmp.
Original CELL reader игнорирует orphan и не превращает его в acknowledged history.
Orphan **остаётся до явной очистки checkpoint**; это не автоматическая privacy
cleanup и не production recovery implementation. Прямое чтение тестом для
проверки bytes отличается от OFF adapter IO, который отдельно считается.

## Тестовая остановка записи

`prepare_sources.py` берёт точный CELL a0f809a и вставляет ровно одну строку
`InterruptedWriteProbe.afterFlush(file)` **только в generated тестовую копию**
ExperienceJournal. Исходный Git blob и production source sets не изменены.
Другие pins: Adapter dde9dfc, Contract 373bfc1, read bridge f367064.
Никакой скрытой модификации hashes: hook явно документирован и drift блокируется.

Probe блокируется latch без busy loop. Он не дописывает запись автоматически.
При «Очистить checkpoint» в том же процессе запись abort'ится; ожидается
завершение future до удаления ключа/файлов. При SIGKILL finally не выполняется,
что и оставляет `.tmp`. Дополнительные старые CELL-06.4 случаи нельзя запускать,
пока paused write держит journal monitor. После abort/kill они снова доступны.

## Реальные результаты разработки

`bash cell-research/android-adapter-gate/tests/test_process_recovery_host.sh`:
- создаёт собственный Java child, ждёт actual flush marker, отправляет ему
  SIGKILL, проверяет exit -9 и запускает read в другом Java process;
- 3 host JVM PASS: interrupted file recovery, duplicate/reopen, OFF zero IO.
- настоящий pinned journal с явным test hook и host AES-GCM fixture;
  **не Android, не AndroidKeyStore и не замена runtime PASS**.

Android assemble/lint проверяются отдельно существующим wrapper:

```bash
source /workspace/.jarvis-tools/env.sh
CELL_GATE_BUILD_REF=$(git rev-parse HEAD) ./gradlew --no-daemon \
  -p cell-research/android-adapter-gate assembleDebug lintDebug
```

## Не проверено

Новые сценарии на Samsung/эмуляторе пока NOT RUN (в облаке нет Android runtime).
Успешная APK компиляция не является process death/Keystore PASS.
Охвачен только interrupt после tmp flush до rename, не torn half-write, kill
после rename до acknowledgement, reboot, power loss, NAND durability, несколько
writers/processes, TTL deadlines или production startup. Package-name guard в
отдельном gate проверяет тестовую Lab строку, не настоящий Lab UID startup.
UI/report export, process-kill button и Android provider требуют device test.
