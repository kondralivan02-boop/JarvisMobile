#!/usr/bin/env bash
set -euo pipefail

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
APK="${1:-bootstrap/build/outputs/apk/debug/bootstrap-debug.apk}"
APKSIGNER="$SDK_ROOT/build-tools/36.0.0/apksigner"
APKANALYZER="$SDK_ROOT/cmdline-tools/latest/bin/apkanalyzer"

fail() {
  echo "Bootstrap APK verification failed: $*" >&2
  exit 1
}

expect_eq() {
  local label="$1"
  local actual="$2"
  local expected="$3"
  [[ "$actual" == "$expected" ]] || fail "$label expected '$expected', got '$actual'"
}

[[ -f "$APK" ]] || fail "APK not found: $APK"
[[ -x "$APKSIGNER" ]] || fail "apksigner not found: $APKSIGNER"
[[ -x "$APKANALYZER" ]] || fail "apkanalyzer not found: $APKANALYZER"

echo "== APK signature =="
"$APKSIGNER" verify --verbose --print-certs "$APK"

echo "== APK manifest contract =="
expect_eq "applicationId" "$("$APKANALYZER" manifest application-id "$APK")" "io.jarvis.mobile.bootstrap"
expect_eq "versionCode" "$("$APKANALYZER" manifest version-code "$APK")" "1"
expect_eq "versionName" "$("$APKANALYZER" manifest version-name "$APK")" "0.1.0-bootstrap"
expect_eq "minSdk" "$("$APKANALYZER" manifest min-sdk "$APK")" "26"
expect_eq "targetSdk" "$("$APKANALYZER" manifest target-sdk "$APK")" "37"

PERMISSIONS="$("$APKANALYZER" manifest permissions "$APK")"
if [[ -n "${PERMISSIONS//[[:space:]]/}" ]]; then
  fail "bootstrap APK unexpectedly declares permissions: $PERMISSIONS"
fi

MANIFEST_XML="$("$APKANALYZER" manifest print "$APK")"
if grep -Eq '<(service|provider)([[:space:]>])' <<<"$MANIFEST_XML"; then
  fail "bootstrap APK unexpectedly declares a service or provider"
fi

ACTIVITY_COUNT="$(grep -c '<activity' <<<"$MANIFEST_XML" || true)"
expect_eq "activity count" "$ACTIVITY_COUNT" "1"

grep -q "io.jarvis.mobile.bootstrap.MainActivity" <<<"$MANIFEST_XML" ||
  fail "launcher MainActivity is missing from merged manifest"

echo "== APK checksum =="
sha256sum "$APK"

echo "Bootstrap APK verification OK"
