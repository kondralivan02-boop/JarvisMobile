#!/usr/bin/env bash
# Build only the separately installed owner-bound Jarvis Lab package.
# Never install automatically and never produce a stable app-debug.apk.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
export ANDROID_SDK_ROOT="$SDK_ROOT" ANDROID_HOME="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"
# Refuse accidental execution on the stable branch or a dirty tracked tree.
EXPECTED_BRANCH="feature/runtime-performance-sampling-20261009"
CURRENT_BRANCH="$(git branch --show-current)"
[[ "$CURRENT_BRANCH" == "$EXPECTED_BRANCH" ]] || {
  echo "BLOCKED: expected $EXPECTED_BRANCH, found ${CURRENT_BRANCH:-detached HEAD}" >&2
  exit 2
}
[[ -z "$(git status --porcelain --untracked-files=no)" ]] || {
  echo "BLOCKED: tracked files have local changes; use a clean checkout" >&2
  exit 2
}
export JARVIS_BUILD_REF="$(git rev-parse --verify HEAD)"

if [[ ! "${JARVIS_LAB_OWNER_DEVICE_SHA256:-}" =~ ^[0-9a-fA-F]{64}$ ]] ||
   [[ ! "${JARVIS_LAB_OWNER_ACCOUNT_SHA256:-}" =~ ^[0-9a-fA-F]{64}$ ]]; then
  echo "BLOCKED: owner-bound Lab requires BOTH JARVIS_LAB_OWNER_*_SHA256 values (64 hex chars each)." >&2
  echo "Set them securely in the build environment; do not paste hashes into chat or commit them." >&2
  exit 2
fi

echo "== Preflight (isolated Lab build only) =="
java_spec="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java.specification.version = //p' | head -n 1)"
[[ "$java_spec" == "17" ]] || {
  echo "BLOCKED: JDK 17 required, found: ${java_spec:-none}" >&2
  exit 2
}
[[ -f "$SDK_ROOT/platforms/android-37.0/android.jar" ]] || {
  echo "BLOCKED: Android SDK platforms/android-37.0 missing" >&2
  exit 2
}
[[ -d "$SDK_ROOT/build-tools/36.0.0" ]] || {
  echo "BLOCKED: Android build-tools/36.0.0 missing" >&2
  exit 2
}
[[ -f "./gradlew" ]] || {
  echo "BLOCKED: gradlew absent (run from full JarvisMobile checkout)" >&2
  exit 2
}
git diff --check

echo "== Kotlin JVM evidence tests =="
if command -v kotlinc >/dev/null 2>&1; then
  bash scripts/test_voice_task_trace.sh
  bash scripts/test_task_evidence_ledger.sh
else
  echo "SKIP JVM runners: standalone kotlinc not installed (Gradle compile still required)"
fi

echo "== Existing Android source validators =="
validators=(
  validate_build_doctor.py
  validate_voice_lifecycle.py
  test_voice_cancellation.py
  validate_runtime_diagnostics.py
  validate_action_contract.py
  validate_agent_truthfulness.py
  validate_agent_step_budget.py
  validate_agent_navigation.py
  validate_camera_flow.py
  validate_local_fast_path.py
  validate_notification_contract.py
  validate_rate_limit_policy.py
  validate_runtime_performance.py
  validate_attachment_contract.py
  validate_openai_contract.py
  validate_security_contract.py
  validate_ui_contract.py
  validate_refresh_lifecycle.py
  test_refresh_lifecycle.py
)
for validator in "${validators[@]}"; do
  python3 "scripts/$validator"
done

echo "== Gradle: Lab only =="
mkdir -p build-logs artifacts/performance-lab
# A unique log preserves every preceding build attempt, including failures.
BUILD_LOG="$(mktemp build-logs/performance-lab.XXXXXXXX.log)"
./gradlew --no-daemon --stacktrace :app:assembleLab \
  2>&1 | tee "$BUILD_LOG"

APK="app/build/outputs/apk/lab/app-lab.apk"
[[ -s "$APK" ]] || {
  echo "FAIL: Lab APK not produced at $APK" >&2
  exit 1
}

aapt="$SDK_ROOT/build-tools/36.0.0/aapt"
apksigner="$SDK_ROOT/build-tools/36.0.0/apksigner"
[[ -x "$aapt" && -x "$apksigner" ]] || {
  echo "FAIL: aapt/apksigner missing in build-tools/36.0.0" >&2
  exit 1
}
package="$("$aapt" dump badging "$APK" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -n 1)"
[[ "$package" == "io.jarvis.mobile.lab" ]] || {
  echo "FAIL: unexpected package '$package'; refusing to publish as Lab" >&2
  exit 1
}
"$apksigner" verify --verbose --print-certs "$APK"

# Never overwrite a prior build from the same commit or earlier APK digest.
ARTIFACT_REPORT="$(bash scripts/publish_lab_apk.sh "$APK" "artifacts/performance-lab" "$JARVIS_BUILD_REF")"
OUTPUT="$(printf '%s\n' "$ARTIFACT_REPORT" | sed -n 's/^ARTIFACT_PATH=//p')"
printf '%s\n' "$ARTIFACT_REPORT"
echo "PASS: Lab-only APK assembled and signature verified."
echo "APK: $OUTPUT"
echo "LOG: $BUILD_LOG"
echo "NOTE: not installed. Before updating, compare its signing certificate with the installed Lab APK."
