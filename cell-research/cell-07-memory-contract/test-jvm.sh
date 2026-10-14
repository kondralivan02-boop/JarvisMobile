#!/usr/bin/env bash
set -euo pipefail
module_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
command -v kotlinc >/dev/null || { echo "BLOCKED: kotlinc required" >&2; exit 1; }
command -v java >/dev/null || { echo "BLOCKED: Java required" >&2; exit 1; }
test_dir="$(mktemp -d)"
trap 'rm -rf -- "$test_dir"' EXIT
mapfile -t sources < <(find "$module_dir/src/main/kotlin" "$module_dir/src/test/kotlin" -name '*.kt' -type f | sort)
kotlinc "${sources[@]}" -include-runtime -d "$test_dir/cell07-tests.jar"
java -cp "$test_dir/cell07-tests.jar" io.jarvis.mobile.cell07.JarvisCellBridgeBoundaryTest
