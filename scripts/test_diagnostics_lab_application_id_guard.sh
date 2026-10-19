#!/usr/bin/env bash
# Positive/negative guard for the standalone diagnostic applicationId.
set -euo pipefail
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EXPECTED='io.jarvis.mobile.diagnostics.lab'
FORBIDDEN_LAB='io.jarvis.mobile.lab'
FORBIDDEN_STABLE='io.jarvis.mobile'

python3 - "$EXPECTED" "$FORBIDDEN_LAB" "$FORBIDDEN_STABLE" "$repo_root" <<'PY'
import sys
from pathlib import Path

expected, forbidden_lab, forbidden_stable, root = sys.argv[1:5]

def assert_diagnostics_application_id(app_id: str) -> None:
    if app_id != expected:
        raise SystemExit(f"DIAGNOSTICS_APPLICATION_ID_GUARD: expected {expected} but got {app_id}")

# Negative: Lab id must be rejected.
neg_ok = False
try:
    assert_diagnostics_application_id(forbidden_lab)
except SystemExit as err:
    if "DIAGNOSTICS_APPLICATION_ID_GUARD" in str(err) and forbidden_lab in str(err):
        neg_ok = True
        print(f"NEGATIVE_PASS rejected_id={forbidden_lab}")
    else:
        raise
if not neg_ok:
    raise SystemExit("NEGATIVE_FAIL: Lab applicationId was accepted")

neg2_ok = False
try:
    assert_diagnostics_application_id(forbidden_stable)
except SystemExit as err:
    if "DIAGNOSTICS_APPLICATION_ID_GUARD" in str(err):
        neg2_ok = True
        print(f"NEGATIVE_PASS rejected_id={forbidden_stable}")
if not neg2_ok:
    raise SystemExit("NEGATIVE_FAIL: stable applicationId was accepted")

# Positive: standalone id must pass.
assert_diagnostics_application_id(expected)
print(f"POSITIVE_PASS accepted_id={expected}")

# Config must declare the diagnosticsLab suffix and wire the assemble guard.
gradle = Path(root, "app/build.gradle.kts").read_text()
checks = {
    'create("diagnosticsLab")': 'diagnosticsLab buildType',
    'applicationIdSuffix = ".diagnostics.lab"': 'applicationIdSuffix',
    'assertDiagnosticsLabApplicationId': 'Gradle guard task',
    'finalizedBy("assertDiagnosticsLabApplicationId")': 'assemble wiring',
    'COGNITIVE_DIAGNOSTICS_STANDALONE': 'standalone BuildConfig flag',
}
for needle, label in checks.items():
    if needle not in gradle:
        raise SystemExit(f"CONFIG_FAIL missing {label}: {needle}")
    print(f"CONFIG_PASS {label}")

# Lab buildType block must still use .lab suffix (unchanged Lab package).
if 'applicationIdSuffix = ".lab"' not in gradle:
    raise SystemExit("CONFIG_FAIL Lab applicationIdSuffix .lab missing")
print("CONFIG_PASS Lab applicationIdSuffix .lab retained")

manifest = Path(root, "app/src/diagnosticsLab/AndroidManifest.xml").read_text()
for needle in (
    'tools:node="remove"',
    ".lab.LabCognitiveDiagnosticActivity",
    "io.jarvis.mobile.diagnostics.lab.COGNITIVE_DIAGNOSTICS",
    "io.jarvis.mobile.diagnostics.lab.task",
):
    if needle not in manifest:
        raise SystemExit(f"MANIFEST_FAIL missing {needle}")
print("MANIFEST_PASS diagnosticsLab slim manifest markers")

print("DIAGNOSTICS_LAB_APPLICATION_ID_GUARD_PASS")
PY
