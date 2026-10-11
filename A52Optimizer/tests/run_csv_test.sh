#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
javac -d "$tmp" app/src/main/java/org/a52/optimizer/CsvCodec.java app/src/main/java/org/a52/optimizer/CsvCompat.java tests/CsvCompatTest.java
java -cp "$tmp" org.a52.optimizer.CsvCompatTest
