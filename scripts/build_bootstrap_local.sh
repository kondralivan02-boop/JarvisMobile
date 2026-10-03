#!/usr/bin/env bash
set -euo pipefail

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export ANDROID_HOME="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"

echo "== Build doctor =="
python3 scripts/validate_build_doctor.py

echo "== Java =="
command -v java >/dev/null
command -v javac >/dev/null || {
  echo "Full JDK 17 is required: javac was not found" >&2
  exit 1
}
JAVA_SPEC_VERSION="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java.specification.version = //p' | head -n 1)"
[[ "$JAVA_SPEC_VERSION" == "17" ]] || {
  echo "Java runtime 17 is required; found specification version: ${JAVA_SPEC_VERSION:-unknown}" >&2
  exit 1
}
java -version
JAVAC_VERSION="$(javac -version 2>&1)"
echo "$JAVAC_VERSION"
case "$JAVAC_VERSION" in
  "javac 17"|"javac 17."*) ;;
  *)
    echo "Full JDK 17 is required; found: $JAVAC_VERSION" >&2
    exit 1
    ;;
esac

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
bash scripts/verify_bootstrap_apk.sh "$APK"
