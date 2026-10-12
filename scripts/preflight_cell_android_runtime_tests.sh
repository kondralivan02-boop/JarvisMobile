#!/usr/bin/env bash
# Isolated TEST host. Default only compiles instrumentation; never builds Jarvis.
set -euo pipefail
repo="$(git rev-parse --show-toplevel)"
gate="$repo/cell-research/android-runtime-gate"
mode="${1:---compile-only}"
blocked() { printf 'BLOCKED: %s\n' "$*" >&2; exit 3; }
[[ "$mode" == --compile-only || "$mode" == --run ]] || blocked 'use --compile-only or --run SERIAL'
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
[[ -n "$sdk" && -f "$sdk/platforms/android-37.0/android.jar" ]] || blocked 'Android SDK android-37.0 required'
export ANDROID_SDK_ROOT="$sdk" ANDROID_HOME="$sdk"
[[ -x "$repo/gradlew" ]] || blocked 'existing repository Gradle Wrapper unavailable'
if [[ "$mode" == --run ]]; then
    [[ $# == 2 && -n "$2" ]] || blocked 'explicit test device/emulator serial required'
    serial="$2"
    adb="$sdk/platform-tools/adb"
    [[ -x "$adb" ]] || blocked 'adb unavailable'
    [[ "$("$adb" -s "$serial" get-state 2>/dev/null)" == device ]] || blocked 'selected Android runtime not connected/authorized'
fi

gradle() {
    # The empty test host does not read owner variables or include app/ modules.
    "$repo/gradlew" --no-daemon -p "$gate" "$@"
}
if [[ "$mode" == --compile-only ]]; then
    gradle compileDebugAndroidTestKotlin processDebugAndroidTestManifest
    printf 'COMPILE PASS: instrumentation source; ANDROID RUNTIME NOT RUN.\n'
    exit 0
fi

# Run only after an explicit SERIAL. This creates/installs the empty test host,
# not io.jarvis.mobile or io.jarvis.mobile.lab. No user permissions are requested.
gradle assembleDebug assembleDebugAndroidTest
apk_from_metadata() {
    python3 - "$1" <<'PY'
import json, pathlib, sys
folder = pathlib.Path(sys.argv[1]).resolve()
metadata = json.loads((folder / 'output-metadata.json').read_text())
assert len(metadata['elements']) == 1, 'Expected one test APK, no splits'
apk = (folder / metadata['elements'][0]['outputFile']).resolve()
assert apk.parent == folder and apk.is_file(), 'APK missing or outside output directory'
print(apk)
PY
}
host="$(apk_from_metadata "$gate/build/outputs/apk/debug")"
test_apk="$(apk_from_metadata "$gate/build/outputs/apk/androidTest/debug")"
analyzer="$(find "$sdk" -type f -name apkanalyzer | sort -V | tail -n 1)"
signer="$(find "$sdk/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
[[ -n "$analyzer" && -n "$signer" && -f "$host" && -f "$test_apk" ]] || blocked 'test APKs/verification tools missing'
[[ "$("$analyzer" manifest application-id "$host")" == io.jarvis.cell.runtimegate ]] || blocked 'unexpected test host package'
[[ "$("$analyzer" manifest application-id "$test_apk")" == io.jarvis.cell.runtimegate.test ]] || blocked 'unexpected instrumentation package'
"$signer" verify "$host"
"$signer" verify "$test_apk"
"$adb" -s "$serial" install -r "$host"
"$adb" -s "$serial" install -r "$test_apk"
log="$gate/build/cell-runtime-result.txt"
"$adb" -s "$serial" shell am instrument -w -r \
    io.jarvis.cell.runtimegate.test/io.jarvis.cell.runtimegate.CellRuntimeInstrumentation | tee "$log"
# am instrument may itself exit zero despite assertions/crashes: inspect results.
python3 - "$log" <<'PY'
import re, sys
text = open(sys.argv[1]).read()
expected = {
    'cell_status': 'PASS', 'cell_pass': '7', 'cell_fail': '0',
    'cell_source': 'a0f809afad99e8a3098df7eda86985d0afedca03',
}
for key, value in expected.items():
    assert re.search(r'^INSTRUMENTATION_RESULT: ' + key + '=' + re.escape(value) + r'\s*$', text, re.M), 'FAIL: ' + key
assert re.search(r'^INSTRUMENTATION_CODE: -1\s*$', text, re.M), 'FAIL: instrumentation completion'
print('ANDROID RUNTIME GATE: 7 PASS (actual instrumentation results)')
PY
