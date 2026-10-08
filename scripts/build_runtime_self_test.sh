#!/usr/bin/env bash
set -euo pipefail

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export ANDROID_HOME="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"

DEVICE_HASH="${JARVIS_OWNER_DEVICE_SHA256:-}"
ACCOUNT_HASH="${JARVIS_OWNER_ACCOUNT_SHA256:-}"
export JARVIS_BUILD_REF="$(git rev-parse HEAD)"

[[ "$DEVICE_HASH" =~ ^[0-9a-fA-F]{64}$ ]] || {
  echo "JARVIS_OWNER_DEVICE_SHA256 must be set to a 64-hex SHA-256 fingerprint" >&2
  exit 2
}
[[ "$ACCOUNT_HASH" =~ ^[0-9a-fA-F]{64}$ ]] || {
  echo "JARVIS_OWNER_ACCOUNT_SHA256 must be set to a 64-hex SHA-256 fingerprint" >&2
  exit 2
}

echo "== Java =="
command -v java >/dev/null
command -v javac >/dev/null
JAVA_SPEC_VERSION="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java.specification.version = //p' | head -n 1)"
[[ "$JAVA_SPEC_VERSION" == "17" ]] || {
  echo "JDK 17 is required; found: ${JAVA_SPEC_VERSION:-unknown}" >&2
  exit 1
}
java -version
javac -version

echo "== Android SDK =="
command -v sdkmanager >/dev/null
test -f "$SDK_ROOT/platforms/android-37.0/android.jar"
test -d "$SDK_ROOT/build-tools/36.0.0"

echo "== Validators =="
python3 scripts/validate_build_doctor.py
python3 scripts/validate_voice_lifecycle.py
python3 scripts/test_voice_cancellation.py
python3 scripts/validate_runtime_diagnostics.py
python3 scripts/validate_action_contract.py
python3 scripts/validate_agent_truthfulness.py
python3 scripts/validate_agent_step_budget.py
python3 scripts/validate_agent_navigation.py
python3 scripts/validate_camera_flow.py
python3 scripts/validate_local_fast_path.py
python3 scripts/validate_notification_contract.py
python3 scripts/validate_rate_limit_policy.py
python3 scripts/validate_runtime_performance.py
python3 scripts/validate_attachment_contract.py
python3 scripts/validate_openai_contract.py
python3 scripts/validate_security_contract.py
python3 scripts/validate_ui_contract.py
python3 scripts/validate_refresh_lifecycle.py
python3 scripts/test_refresh_lifecycle.py

echo "== Gradle =="
chmod +x gradlew
./gradlew --no-daemon --version

LOG_DIR="${JARVIS_BUILD_LOG_DIR:-build-logs}"
ARTIFACT_DIR="${JARVIS_ARTIFACT_DIR:-artifacts/runtime-self-test}"
mkdir -p "$LOG_DIR" "$ARTIFACT_DIR"
LOG="$LOG_DIR/runtime-self-test-last.log"

echo "== Build owner-bound app =="
set +e
./gradlew --no-daemon --stacktrace :app:assembleDebug 2>&1 | tee "$LOG"
GRADLE_STATUS=${PIPESTATUS[0]}
set -e

if (( GRADLE_STATUS != 0 )); then
  echo "Build failed; full Gradle log: $LOG" >&2
  exit "$GRADLE_STATUS"
fi

APK="app/build/outputs/apk/debug/app-debug.apk"
test -f "$APK"

cp "$APK" "$ARTIFACT_DIR/app-debug.apk"
sha256sum "$ARTIFACT_DIR/app-debug.apk" | tee "$ARTIFACT_DIR/app-debug.sha256"

APKSIGNER="$(find "$SDK_ROOT/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
[[ -n "$APKSIGNER" ]] || {
  echo "apksigner not found under $SDK_ROOT/build-tools" >&2
  exit 1
}
"$APKSIGNER" verify --verbose --print-certs "$ARTIFACT_DIR/app-debug.apk"

echo "== Result =="
ls -lh "$ARTIFACT_DIR/app-debug.apk"
echo "APK: $ARTIFACT_DIR/app-debug.apk"
echo "SHA256: $ARTIFACT_DIR/app-debug.sha256"
echo "LOG: $LOG"
