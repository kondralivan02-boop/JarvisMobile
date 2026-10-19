#!/usr/bin/env bash
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
publisher="$repo_root/scripts/publish_lab_apk.sh"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
printf one > "$work/source.apk"
ref="0123456789abcdef0123456789abcdef01234567"
first="$(bash "$publisher" "$work/source.apk" "$work/out" "$ref")"
path="$(printf '%s\n' "$first" | sed -n 's/^ARTIFACT_PATH=//p')"
[[ -f "$path" && "$(cat "$path")" == one ]]
[[ -f "${path%/*}/JarvisLab.sha256" ]]
(cd "${path%/*}" && sha256sum -c JarvisLab.sha256 >/dev/null)
if bash "$publisher" "$work/source.apk" "$work/out" "$ref" >/dev/null 2>&1; then
    echo 'FAIL: duplicate result overwrote an artifact' >&2; exit 1;
fi
[[ "$(cat "$path")" == one ]]
printf two > "$work/source.apk"
second="$(bash "$publisher" "$work/source.apk" "$work/out" "$ref")"
path2="$(printf '%s\n' "$second" | sed -n 's/^ARTIFACT_PATH=//p')"
[[ "$path" != "$path2" && "$(cat "$path")" == one && "$(cat "$path2")" == two ]]
ln -s "$work/source.apk" "$work/source-link.apk"
if bash "$publisher" "$work/source-link.apk" "$work/other" "$ref" >/dev/null 2>&1; then
    echo 'FAIL: symlink source accepted' >&2; exit 1;
fi
ln -s "$work/out" "$work/link"
if bash "$publisher" "$work/source.apk" "$work/link" "$ref" >/dev/null 2>&1; then
    echo 'FAIL: symlink output root accepted' >&2; exit 1;
fi
if bash "$publisher" "$work/source.apk" "$work/other" badsha >/dev/null 2>&1; then
    echo 'FAIL: invalid commit SHA accepted' >&2; exit 1;
fi
bash "$publisher" "$work/source.apk" "$work/other" "$ref" >/dev/null
grep -q 'scripts/publish_lab_apk.sh' "$repo_root/scripts/build_lab.sh"
grep -q 'scripts/publish_lab_apk.sh' "$repo_root/scripts/build_performance_lab.sh"
! grep -q 'performance-lab-last.log' "$repo_root/scripts/build_performance_lab.sh"
echo 'IMMUTABLE_LAB_ARTIFACTS: PASS (isolated fake APK; no Android build)'
