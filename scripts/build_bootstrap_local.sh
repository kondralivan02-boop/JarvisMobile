#!/usr/bin/env bash
set -euo pipefail

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export ANDROID_HOME="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"

echo "== Build doctor =="
python3 scripts/validate_build_doctor.py

echo "== Java =="
java -version

echo "== Gradle wrapper =="
./gradlew --version

echo "== Android SDK =="
command -v sdkmanager >/dev/null
sdkmanager --version

echo "== Installed platform =="
test -f "$SDK_ROOT/platforms/android-37.0/android.jar"
test -d "$SDK_ROOT/build-tools/36.0.0"

echo "== Bootstrap compile =="
LOG_DIR="${JARVIS_BUILD_LOG_DIR:-build-logs}"
mkdir -p "$LOG_DIR"
LOG="$LOG_DIR/bootstrap-last.log"

set +e
./gradlew --no-daemon --stacktrace :bootstrap:assembleDebug 2>&1 | tee "$LOG"
GRADLE_STATUS=${PIPESTATUS[0]}
set -e

if (( GRADLE_STATUS != 0 )); then
  echo "Bootstrap build failed; full Gradle log: $LOG" >&2
  exit "$GRADLE_STATUS"
fi

APK="bootstrap/build/outputs/apk/debug/bootstrap-debug.apk"
test -f "$APK"

echo "== APK =="
ls -lh "$APK"
sha256sum "$APK"
