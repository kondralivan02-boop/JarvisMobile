#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
javac -d "$tmp" app/src/main/java/org/a52/optimizer/SamplingPlan.java app/src/main/java/org/a52/optimizer/CsvCodec.java tests/SamplingPlanTest.java
java -cp "$tmp" org.a52.optimizer.SamplingPlanTest
bash tests/run_csv_test.sh
bash tests/run_lag_test.sh
python3 validate.py
python3 -m unittest discover -s tests -p test_frame_probe.py -v
python3 -m unittest discover -s tests -p test_perfetto_capture.py -v
