#!/usr/bin/env bash
set -euo pipefail
base="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
command -v adb >/dev/null || { echo 'BLOCKED: adb missing'; exit 2; }
# Use a single explicit connected device; never silently choose a random phone.
mapfile -t devices < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
if [[ ${#devices[@]} != 1 ]]; then
    echo "BLOCKED: exactly one authorized Android device required; found ${#devices[@]}"
    exit 2
fi
serial="${devices[0]}"
app="$base/build/outputs/apk/debug/Cell07StorageGate-debug.apk"
tests="$base/build/outputs/apk/androidTest/debug/Cell07StorageGate-debug-androidTest.apk"
[[ -f "$app" && -f "$tests" ]] || { echo 'BLOCKED: build app and instrumentation APK first'; exit 2; }
# Install only this test package/test runner; no Jarvis update, uninstall or data clearing.
adb -s "$serial" install -r "$app"
adb -s "$serial" install -r "$tests"
runner='io.jarvis.cell07.storagegate.test/io.jarvis.cell07.storagegate.StorageInstrumentation'
phase() {
    local result
    result="$(adb -s "$serial" shell am instrument -w -e phase "$1" -e mode "$2" "$runner")"
    printf '%s\n' "$result"
    [[ "$result" != *CELL072_FAILED* && "$result" != *INSTRUMENTATION_FAILED* && "$result" != *'INSTRUMENTATION_RESULT: shortMsg'* ]]
    [[ "$result" == *"$3 $2"* ]]
}
force_stop() {
    adb -s "$serial" shell am force-stop io.jarvis.cell07.storagegate
    local remaining
    remaining="$(adb -s "$serial" shell 'pidof io.jarvis.cell07.storagegate || true')"
    remaining="${remaining//$'\r'/}"
    [[ -z "$remaining" ]] || { echo 'FAIL: test app process still alive after force-stop'; return 1; }
}
passed=0
for mode in READ OFF DELETE WIPE INTERRUPTED TAMPERED MISSING_KEY; do
    # Do not erase existing checkpoints silently: prepare fails if one exists.
    phase prepare "$mode" CELL072_PREPARED
    force_stop
    phase verify "$mode" CELL072_VERIFIED
    force_stop
    phase verify "$mode" CELL072_VERIFIED
    phase cleanup "$mode" CELL072_CLEANED
    passed=$((passed + 1))
done
printf 'CELL-07.2 ANDROID RUNTIME: %s PASS\n' "$passed"
