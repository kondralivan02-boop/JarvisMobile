#!/usr/bin/env bash
set -euo pipefail

# Publication step only. No Gradle, signing, install, network or cleanup.
# An exclusive per-content directory prevents accidental overwrite even when
# the same commit is built repeatedly or two builders race.
if (( $# != 3 )); then
    echo 'Usage: publish_lab_apk.sh APK OUTPUT_DIRECTORY FULL_COMMIT_SHA' >&2
    exit 2
fi
apk="$1"
root="$2"
ref="$3"
[[ -f "$apk" && -s "$apk" && ! -L "$apk" ]] || {
    echo 'BLOCKED: source APK missing/empty/symlink' >&2; exit 2;
}
[[ "$ref" =~ ^[0-9a-fA-F]{40}$ ]] || {
    echo 'BLOCKED: full commit SHA required' >&2; exit 2;
}
[[ ! -L "$root" ]] || { echo 'BLOCKED: symlink artifact root' >&2; exit 2; }
mkdir -p -- "$root"
[[ -d "$root" && ! -L "$root" ]] || {
    echo 'BLOCKED: unsafe artifact root' >&2; exit 2;
}
sha="$(sha256sum -- "$apk" | cut -d' ' -f1)"
name="JarvisLab-${ref:0:12}-${sha:0:16}"
dest="$root/$name"
if ! mkdir -- "$dest"; then
    echo "BLOCKED: artifact destination already exists: $dest" >&2
    exit 3
fi
# Never delete partial data after failure; inspect and report PARTIAL.
# All previously published artifact directories remain untouched.
cp -- "$apk" "$dest/JarvisLab.apk"
actual="$(sha256sum -- "$dest/JarvisLab.apk" | cut -d' ' -f1)"
[[ "$actual" == "$sha" ]] || { echo 'FAILED: copied APK SHA mismatch' >&2; exit 4; }
printf '%s  %s\n' "$actual" 'JarvisLab.apk' > "$dest/JarvisLab.sha256"
printf 'ARTIFACT_PATH=%s\nARTIFACT_SHA256=%s\n' "$dest/JarvisLab.apk" "$actual"
