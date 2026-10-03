#!/usr/bin/env python3
from pathlib import Path
import hashlib
import sys

ROOT = Path(__file__).resolve().parents[1]
errors = []

def require(ok: bool, message: str) -> None:
    if not ok:
        errors.append(message)

wrapper = ROOT / "gradle/wrapper/gradle-wrapper.jar"
props = ROOT / "gradle/wrapper/gradle-wrapper.properties"
settings = ROOT / "settings.gradle.kts"
workflow = ROOT / ".github/workflows/android-build.yml"
bootstrap_build = ROOT / "bootstrap/build.gradle.kts"
bootstrap_manifest = ROOT / "bootstrap/src/main/AndroidManifest.xml"
bootstrap_activity = ROOT / "bootstrap/src/main/java/io/jarvis/mobile/bootstrap/MainActivity.java"

require(wrapper.exists(), "Missing gradle-wrapper.jar")

if wrapper.exists():
    actual = hashlib.sha256(wrapper.read_bytes()).hexdigest()
    require(
        actual == "497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7",
        "Unexpected Gradle 9.6 wrapper JAR SHA-256: " + actual,
    )

props_text = props.read_text(encoding="utf-8") if props.exists() else ""
require(
    "gradle-9.6.0-bin.zip" in props_text,
    "Gradle wrapper must target 9.6.0",
)
require(
    "distributionSha256Sum=bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01"
    in props_text,
    "Gradle 9.6 distribution checksum is missing",
)

settings_text = settings.read_text(encoding="utf-8") if settings.exists() else ""
require('include(":bootstrap")' in settings_text, "Bootstrap module is not included")

for path in (bootstrap_build, bootstrap_manifest, bootstrap_activity):
    require(path.exists(), "Missing bootstrap file: " + str(path.relative_to(ROOT)))

workflow_text = workflow.read_text(encoding="utf-8") if workflow.exists() else ""
require(
    ":bootstrap:assembleDebug" in workflow_text,
    "CI must build bootstrap APK first",
)
require(
    ":app:assembleDebug" in workflow_text,
    "CI must still attempt the full app after bootstrap",
)
require(
    workflow_text.find(":bootstrap:assembleDebug") <
    workflow_text.find(":app:assembleDebug"),
    "Bootstrap build must happen before full app build",
)

if errors:
    print("\n".join(errors), file=sys.stderr)
    raise SystemExit(1)

print("Build doctor OK")
