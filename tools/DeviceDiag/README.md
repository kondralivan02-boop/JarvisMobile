# DeviceDiag 1.0.0

Отдельный Android-проект, package `io.devicediag`, minSdk 26, targetSdk/compileSdk 36.
Не входит в Gradle-проект JarvisMobile и не является его зависимостью.

## Назначение

Локальная пассивная диагностика через публичные Android API. Сбор отчёта выполняется
в рабочем потоке. Последний TXT/JSON хранится во внутреннем хранилище приложения,
без backup. Сохранение пользовательской копии — через Storage Access Framework.
Передача — только явный выбор приложения пользователем с временным read-only URI grant.
Предпросмотр ограничен 200000 символами; слишком большой clipboard не обрезается,
предлагается полный файл TXT/JSON. Список подробных пакетов ограничен 250,
OEM-подборки — 60; ограничение явно отражено в отчёте.

## Проверки

CommonDeviceDiagnostics, HardwareDiagnostics, PackageDiagnostics,
GoogleMicroGDiagnostics, HuaweiDiagnostics, SamsungDiagnostics,
AndroidServicesDiagnostics, PermissionDiagnostics, ReportExporter.

Huawei/Samsung-модули активируются только по производителю. Google/microG проверяются
через сведения о пакете, label, components, metadata keys и сертификат,
без выполнения сервисов. В отчёт не попадают имена аккаунтов, email,
токены, сообщения, пользовательские файлы или приватные ключи.

`PackageManager` может возвращать подменённый сертификат, поэтому известный Google
сертификат не является доказательством оригинального кода или работы spoofing.
microG-hw SignatureService и permissions фиксируются как признаки, не как доказательство.
EMUI/One UI, CSC, verified boot и bootloader state честно помечаются недоступными,
если нет публичного API. Hidden API, reflection/getprop, shell и root не используются.

## Разрешения

- QUERY_ALL_PACKAGES: инвентаризация установленных приложений и поиск GBox/OEM компонентов.
- GET_ACCOUNTS: проверка типов/количества доступных аккаунтов; runtime prompt не запускается.
  При отсутствии grant выводится ограничение. Authenticator types могут быть видимы отдельно.
- USE_BIOMETRIC: нормальное разрешение для проверки `canAuthenticate`; сканирование не запускается.

INTERNET отсутствует. Нет runtime permission requests, сетевых SDK, аналитики и рекламы.
Камера/микрофон/уведомления не запрашиваются; readiness grants относятся к DeviceDiag,
а не Jarvis или всему устройству. Автоматическое исправление отсутствует.

## Воспроизведение

В подготовленной среде JDK 17, Gradle Wrapper 9.6 и Android SDK 36:

```bash
bash test.sh # Kotlin CLI требуется только для JVM-тестов
./gradlew --no-daemon :app:assembleDebug
```

`dist/DeviceDiag.apk` — подписанная диагностическая debug APK, не магазинный релиз.
SHA-256 и build metadata находятся рядом. Ключ подписи в репозиторий не входит.

## Испытания на устройствах (ещё не выполнены)

Huawei BNE-LX1 Android 12 / EMUI 13 и Samsung SM-A525F Android 14 / One UI 6.1:
установить APK, собрать отчёт, проверить соответствующий OEM-раздел и GMS/microG,
просмотр, clipboard, TXT/JSON через системный picker и передачу файла.
Закрыть/повернуть Activity во время сбора: не должно быть падения или повторного запуска.
Повторно открыть приложение: последний отчёт должен сохраниться.
Проверить отсутствие запросов чувствительных разрешений и системных изменений.
Совместимость API проверена сборкой, фактическая работа на этих устройствах не объявляется проверенной.
