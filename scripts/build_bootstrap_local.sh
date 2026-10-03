#!/usr/bin/env bash
set -euo pipefail

echo "== Java =="
java -version

echo "== Gradle wrapper =="
./gradlew --version

echo "== Android SDK =="
sdkmanager --version

echo "== Installed platform =="
test -f "${ANDROID_SDK_ROOT}/platforms/android-37/android.jar"
test -d "${ANDROID_SDK_ROOT}/build-tools/36.0.0"

echo "== Bootstrap compile =="
./gradlew --no-daemon --stacktrace :bootstrap:assembleDebug

APK="bootstrap/build/outputs/apk/debug/bootstrap-debug.apk"
test -f "$APK"

echo "== APK =="
ls -lh "$APK"
sha256sum "$APK"
