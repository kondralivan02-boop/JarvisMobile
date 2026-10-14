#!/usr/bin/env bash
set -euo pipefail
base="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
python3 "$base/prepare_sources.py"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
mapfile -t sources < <(find "$base/build/generated/pinned" -name '*.kt' -type f | sort)
kotlinc "${sources[@]}" "$base/src/main/java/io/jarvis/cell07/storagegate/GateStore.kt" "$base/tests/StorageHostTest.kt" -include-runtime -d "$work/tests.jar"
java -cp "$work/tests.jar" io.jarvis.cell07.storagegate.StorageHostTestKt
