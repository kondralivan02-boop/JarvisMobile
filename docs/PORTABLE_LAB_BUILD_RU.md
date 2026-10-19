# Jarvis Lab — переносимая сборка на Windows (только диск D:)

Версия инструкции: 2026-10-19. Цель: подготовить Android SDK и создать **Lab APK**, не используя GitHub Actions и не загружая SDK в GitHub. Точка входа: `scripts/portable_lab_windows.ps1`. Исходники Jarvis должны оставаться в **приватном** GitHub; все большие SDK/Gradle/модельные файлы хранятся локально на D:. Установка и сборка **не запускаются автоматически**.

## 0. Что уже есть в репозитории

- `.devcontainer/setup-android.sh`: штатный Linux SDK installer с официальным закреплённым ZIP и SHA-256.
- `scripts/build_lab.sh`: полная Linux-сборка с валидаторами, JVM тестами, `:app:assembleLab` и проверкой APK.
- `scripts/prepare_hearing_models.py` + `scripts/hearing_models.lock.json`: Lab speech assets с SHA-256.
- `scripts/verify_lab_update.sh`: проверка совместимости подписи старого и нового Lab APK.
- `scripts/portable_lab_windows.ps1`: **новый** Windows-комплект на D:, InstallSdk / Check / Build; запускает валидаторы из актуального `build_lab.sh`, host suites при наличии Kotlin+Git Bash, `:app:assembleLab` через `gradlew.bat`, затем проверяет package + apksigner + SHA-256. Использует отдельные локальные каталоги и не устанавливает что-либо в системный Windows.

Это **не полностью офлайн-сборка**. Для первичной установки компонентов и зависимостей Gradle/ASR требуется интернет. В случае блокировки загрузки скрипт возвращает ошибку, а не объявляет успех.

## 1. Что скачать ОДИН РАЗ (можно через браузер + VPN)

1. **Android Command-line Tools for Windows** (не Android Studio): официальная страница [Android Developers](https://developer.android.com/studio), раздел *Command line tools only*, Windows, файл `commandlinetools-win-15859902_latest.zip`. Положить **не распаковывая** в `D:\Downloads\commandlinetools-win-15859902_latest.zip`. SHA-256 Google: `90ae805d20434428bffcb699c290860f19bb5f66a67e6b330067e3de801fb04a`. Скрипт проверяет его автоматически.
2. **JDK 17 для Windows x64 в ZIP** (не installer): [Eclipse Temurin 17](https://adoptium.net/temurin/releases/?version=17&os=windows&arch=x64&package=jdk). Распаковать на D: так, чтобы файл `D:\Tools\JDK17\bin\java.exe` существовал. Если архив создал вложенную папку `jdk-17...`, перенести её содержимое в `D:\Tools\JDK17` или передать фактическую папку через `-JavaHome`. *Не нужен JDK 21 и не нужен Android Studio.*
3. **Python 3.11+ (Windows x64)**: если Python уже есть, отдельно скачивать не надо. Иначе [официальная страница Python](https://www.python.org/downloads/windows/); установка в `D:\Tools\Python`, без системного install-for-all-users. При сборке используйте `-PythonExe D:\Tools\Python\python.exe`. Скрипт SDK может работать без Python, но проверка исходников и сборка требуют Python.
4. **Git for Windows**: если уже установлен `D:\Tools\Git`, ничего не скачивать. [Официальный Git](https://git-scm.com/downloads/win) понадобится только при отсутствии Git. Git Bash используется для дополнительных JVM тестов. Наличие `kotlinc` желательно, иначе эти тесты будут явно **SKIPPED**.

Архив Android SDK не хранить в приватном репозитории; кэш SDK будет в `D:\JarvisBuild\android-sdk`. **Проверка ZIP по SHA-256 обязательна.**

## 2. Получить исходники Jarvis Lab на D:

В PowerShell (путь к Git подстроить под реально установленный):

```powershell
New-Item -ItemType Directory -Force D:\Projects | Out-Null
Set-Location D:\Projects
& 'D:\Tools\Git\cmd\git.exe' clone --branch experiment/lab-cognitive-e3-1b-android-sampler-20261019 https://github.com/kondralivan02-boop/JarvisMobile.git JarvisMobile
Set-Location D:\Projects\JarvisMobile
```

Если репозиторий уже есть на D:, **не клонируйте повторно**. Откройте его рабочий каталог и убедитесь, что это нужная ветка. Для приватного GitHub Git может запросить вход через браузер; не присылайте пароли или токены в чат. Если GitHub недоступен на этом ПК, остановитесь: обычный ZIP исходников не содержит commit metadata для безопасного Build. Существующая авторизованная Linux/Codex среда остаётся альтернативой.

## 3. Установить SDK на D: (я подготовила скрипт)

Запускать **из корня клонированного JarvisMobile** в обычном PowerShell:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\portable_lab_windows.ps1 -Mode InstallSdk
```

Скрипт проверяет JDK 17, SHA-256 скачанного ZIP, распаковывает `cmdline-tools`, вызывает `sdkmanager --licenses` (**лицензии принимает сам пользователь**), затем устанавливает `platforms;android-37.0`, `build-tools;36.0.0`, `platform-tools`.

Если URL Google или хранилища пакетов не открываются, загрузка **BLOCKED**. Скрипт не обходит ограничения сети и не отключает проверку сертификатов. Перенос уже установленного SDK с другой собственной машины возможен только после повторного `-Mode Check`.

Проверить установку отдельно:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\portable_lab_windows.ps1 -Mode Check
```

Ожидаемое сообщение: `PREFLIGHT PASS`. Оно подтверждает **только SDK**, не Android BUILD.

## 4. Собрать Jarvis Lab

После установки SDK и Python, в чистом репозитории на правильной ветке:

```powershell
& 'D:\Tools\Git\cmd\git.exe' rev-parse HEAD
& 'D:\Tools\Git\cmd\git.exe' status --porcelain
```

Скопируйте **полный фактический 40-символьный HEAD** из первой команды и подставьте вместо `ВАШ_SHA` (не буквально):

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\portable_lab_windows.ps1 -Mode Build -ExpectedCommit "ВАШ_SHA" -PythonExe "D:\Tools\Python\python.exe"
```

Если Python уже доступен в PATH, параметр `-PythonExe` можно убрать. При несовпадении SHA, грязном checkout или другой ветке Build откажется работать.

**Для обновления уже установленного Lab** укажите прежний настоящий APK через `-PreviousLabApk "D:\Downloads\старый-JarvisLab.apk"`. Скрипт сравнит package и SHA-256 сертификата подписи и не допустит обновление чужой подписью. Без старого APK проверка совместимости не выполняется: **не удаляйте работающий Jarvis и не обновляйте его поверх старой установки**.

После реального `BUILD PASS` файл появляется в:

`D:\JarvisBuild\artifacts\JarvisLab-<первые 8 символов SHA>.apk`

Программа также выводит SHA-256 готового APK. В репозитории нет секретов владельца; режим только **enrollment-only**. OwnerGate и trusted path не меняются, E3.2/CELL остаются HOLD/OFF. Приложение не устанавливается на телефон автоматически. Реальное размещение APK в GitHub и Google Drive требует отдельного шага согласно `docs/ARTIFACT_STORAGE_POLICY.md`.

## 5. Если уже есть готовая Linux-среда

Никакого второго SDK и Windows не нужно. В существующем авторизованном checkout с JDK 17:

```bash
export ANDROID_SDK_ROOT="$HOME/.jarvis-android-sdk"
bash .devcontainer/setup-android.sh
bash scripts/build_lab.sh
```

`scripts/build_lab.sh` сам проверяет APK, package ID и подпись. Путь установки SDK можно сохранять между сборками. Если текущая платформа уже содержит Android SDK и Gradle-кэш, повторные загрузки не требуются.

## 6. Диагностика ошибок

- `JDK17_MISSING`: неправильная структура распакованного JDK.
- `TOOLS_ZIP_SHA256_MISMATCH`: неполный/изменённый архив; не использовать.
- `SDK_INCOMPLETE`: sdkmanager не установил нужные пакеты (часто сеть или непринятые лицензии).
- `HEAD_MISMATCH` / `DIRTY_WORKTREE`: проверить ветку и завершённые коммиты, не обходить проверку.
- `PYTHON_MISSING`: указать существующий `python.exe` на D:.
- `COMMAND_FAILED`: читать вывод конкретной команды и не считать APK собранным.
- `SIGNER_CHANGED`: прежняя установленная Lab не может быть безопасно обновлена новым ключом.
- `ARTIFACT_EXISTS_DIFFERENT_HASH`: старый артефакт не перезаписывается.

### Уровни подтверждения

`PREFLIGHT PASS` = инструменты найдены. `ANDROID BUILD PASS` = реальная Gradle-сборка. `APK BUILD PASS` + SHA256 = файл есть и проверен. `DEVICE VERIFIED` = отдельное фактическое испытание на Galaxy A52. Не путать.

**Особенность временной среды ChatGPT:** установленный SDK в вашей Windows-папке не становится автоматически доступным этому чату. Развернуть SDK нужно на реальной машине, которая может выполнять Gradle (ПК или существующая удалённая среда). GitHub Actions не требуется.
