# CELL-05.5 — устранение конфликта AES-GCM с Android Keystore

Дата: 2026-10-12. Ветка: `research/cell-05-5-keystore-gcm-20261012`, исходная исследовательская контрольная точка CELL-05.4 `a26d5dafe1275b4323035ab50e025fdcea6b3c34`.

## Установленная ошибка

`ExperienceJournal.encrypt()` передавал `GCMParameterSpec(128, iv)` в `Cipher.init(ENCRYPT_MODE, ...)`, самостоятельно генерируя IV через `SecureRandom`. При этом кандидат `LabExperienceFactory` создаёт Android Keystore AES-256-GCM ключ с `setRandomizedEncryptionRequired(true)`. В Android Keystore такая конфигурация **отклоняет любой caller-provided IV при шифровании**, даже случайный, поэтому будущая Lab-интеграция могла бы успешно создать writer, но затем терять события при попытке шифрования.

Официальный контракт: https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder#setRandomizedEncryptionRequired(boolean)

## Исправление

В `cell-research/android-memory/src/ExperienceJournal.kt`:

- `Cipher.init(Cipher.ENCRYPT_MODE, key)` без IV от вызывающего кода;
- затем IV берётся из самого провайдера: `cipher.iv`;
- допускается строго 12 байт, иначе необязательная запись завершается ошибкой, а Android-команда продолжает работать по существующему механизму изоляции ошибок;
- заголовок, формат AES-GCM, AAD, структура шифротекста и путь дешифрования сохранены;
- политика `setRandomizedEncryptionRequired(true)` **не ослаблена**.

Изменён только код `cell-research/`, не Android app source set.

## Повторяемый адресный тест

Добавлены:

- `cell-research/android-memory/tests/GcmCryptoRegressionJvmTest.kt`;
- `cell-research/android-memory/test_gcm_host.sh`.

Команда из корня репозитория:

`bash cell-research/android-memory/test_gcm_host.sh`

Тест состоит из двух частей. Сначала проверяется исходник: функция encrypt обязана запускать Cipher без заданного IV и брать его из `cipher.iv`; попытка вернуть `GCMParameterSpec` в блок шифрования приводит к ошибке до компиляции. Затем `kotlinc` собирает **реальный изменённый** Kotlin-файл с автономным JVM-регрессионным тестом.

## ПРОВЕРЕНО в текущей среде

- Встроенная JVM: Kotlin compiler 1.9.0, OpenJDK 21.
- **5/5 PASS**: независимые IV для одинакового события/ключа, повторное открытие шифрованного журнала, отбрасывание повреждённого шифротекста, отбрасывание неправильного ключа, отсутствие IO при выключенном модуле.
- Контрольный негативный тест: искусственно возвращён caller-supplied IV в копии исходника; защитный скрипт завершается с кодом **2** до компиляции. **PASS**.
- Исходный Kotlin-класс получен из архивного Library-файла с Git blob `aeb0566e2c12ccbf317ec44a81992a35160d9244`, адресно исправлен; полученный blob **побайтно совпал с опубликованным GitHub**: `d281bc4f9980c85bdbbf41657e664d3e22f93299`.
- Git blob нового JVM-теста: `faddb58d79dba2d737d98946d770bd38ce6fce9a`; скрипта: `3a1b0e023e5e4ca332b00dc07e51a571b62efaa9`. Эти GitHub blobs также побайтно совпали с локально выполненными файлами.
- GitHub Actions, платные API, внешние сборочные сервисы не запускались.

## НЕ ПРОВЕРЕНО

- Настоящий Android Keystore, реальные параметры и поддержка выбранного IV на A52.
- Полная Android Gradle-компиляция; Android SDK в доступной локальной среде не найден.
- Встраивание в существующий Lab APK, подписанная APK, устройство, энергопотребление и устойчивость при падении процесса.
- Старые наборы CELL-05.3 (**52 JVM + 4 Android-заглушки**) не повторялись, поскольку изменился лишь криптографический путь и добавлен адресный автономный тест.
- Шифрованная память всё ещё не влияет на планировщик агента, не подтверждает текущее физическое состояние и не даёт новых разрешений.
- JVM-тесты не могут доказать отсутствие ошибок реального аппаратного Android Keystore.

## Следующий шаг

Проверить `bash cell-research/android-memory/test_gcm_host.sh` в реальном checkout и с реальным Android SDK собрать *только* изолированный Lab-only кандидат. До физического Android Keystore/A52 прогона не называть проблему окончательно закрытой на устройстве. Сохранять режим памяти OFF по умолчанию; не трогать рабочие ветки Jarvis, OwnerGate и GitHub Actions.
