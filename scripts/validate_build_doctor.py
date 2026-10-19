#!/usr/bin/env python3
from pathlib import Path
import hashlib
import json
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
errors = []

def require(ok: bool, message: str) -> None:
    if not ok:
        errors.append(message)

wrapper = ROOT / "gradle/wrapper/gradle-wrapper.jar"
props = ROOT / "gradle/wrapper/gradle-wrapper.properties"
gradle_properties = ROOT / "gradle.properties"
root_build = ROOT / "build.gradle.kts"
app_build = ROOT / "app/build.gradle.kts"
settings = ROOT / "settings.gradle.kts"
workflow = ROOT / ".github/workflows/android-build.yml"
bootstrap_build = ROOT / "bootstrap/build.gradle.kts"
bootstrap_manifest = ROOT / "bootstrap/src/main/AndroidManifest.xml"
bootstrap_activity = ROOT / "bootstrap/src/main/java/io/jarvis/mobile/bootstrap/MainActivity.java"
app_manifest = ROOT / "app/src/main/AndroidManifest.xml"
devcontainer = ROOT / ".devcontainer/devcontainer.json"
android_setup = ROOT / ".devcontainer/setup-android.sh"
local_bootstrap = ROOT / "scripts/build_bootstrap_local.sh"
verify_bootstrap = ROOT / "scripts/verify_bootstrap_apk.sh"
runtime_build = ROOT / "scripts/build_runtime_self_test.sh"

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


gradle_properties_text = (
    gradle_properties.read_text(encoding="utf-8")
    if gradle_properties.exists()
    else ""
)
root_build_text = (
    root_build.read_text(encoding="utf-8")
    if root_build.exists()
    else ""
)
app_build_text = (
    app_build.read_text(encoding="utf-8")
    if app_build.exists()
    else ""
)

require(
    'id("com.android.application") version "9.4.1" apply false' in root_build_text,
    "Root build must stay on Android Gradle Plugin 9.4.1 during first-APK stabilization",
)
require(
    "android.builtInKotlin=false" not in gradle_properties_text.replace(" ", ""),
    "AGP 9 built-in Kotlin must remain enabled",
)
require(
    "org.jetbrains.kotlin.android" not in root_build_text
    and "org.jetbrains.kotlin.android" not in app_build_text
    and "kotlin-android" not in root_build_text
    and "kotlin-android" not in app_build_text,
    "Do not apply the legacy Kotlin Android plugin with AGP 9 built-in Kotlin",
)
require(
    'Regex("^[0-9a-fA-F]{64}$")' in app_build_text
    and "ownerDeviceSha256.isBlank() && ownerAccountSha256.isBlank()" in app_build_text
    and 'ownerDeviceSha256.lowercase()' in app_build_text
    and 'ownerAccountSha256.lowercase()' in app_build_text,
    "Owner binding hashes must be validated and normalized before BuildConfig generation",
)
require(
    'JARVIS_BUILD_REF' in app_build_text
    and '"BUILD_REF"' in app_build_text
    and 'Regex("^[0-9a-fA-F]{40}$")' in app_build_text,
    "Runtime build identity must be validated and embedded in BuildConfig",
)

settings_text = settings.read_text(encoding="utf-8") if settings.exists() else ""

require(app_manifest.exists(), "Missing app AndroidManifest.xml")
if app_manifest.exists():
    try:
        manifest_root = ET.parse(app_manifest).getroot()
        android_ns = "{http://schemas.android.com/apk/res/android}"
        component_map = {
            "activity": [
                ("MainActivity.kt", "app/src/main/java/io/jarvis/mobile/MainActivity.kt"),
            ],
            "service": [
                ("ScreenCaptureService.kt", "app/src/main/java/io/jarvis/mobile/vision/ScreenCaptureService.kt"),
                ("VoiceForegroundService.kt", "app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt"),
                ("JarvisNotificationListenerService.kt", "app/src/main/java/io/jarvis/mobile/notifications/JarvisNotificationListenerService.kt"),
                ("JarvisAccessibilityService.kt", "app/src/main/java/io/jarvis/mobile/accessibility/JarvisAccessibilityService.kt"),
            ],
        }
        declared = set()
        application = manifest_root.find("application")
        if application is not None:
            for tag in ("activity", "service"):
                for node in application.findall(tag):
                    name = node.attrib.get(android_ns + "name", "")
                    if name:
                        declared.add(name)

        expected_declared = {
            ".MainActivity",
            ".vision.ScreenCaptureService",
            ".voice.VoiceForegroundService",
            ".notifications.JarvisNotificationListenerService",
            ".accessibility.JarvisAccessibilityService",
        }
        require(
            expected_declared.issubset(declared),
            "App manifest is missing one or more required Android components",
        )

        for _, entries in component_map.items():
            for _, source_path in entries:
                require(
                    (ROOT / source_path).exists(),
                    "Manifest component class is missing: " + source_path,
                )
    except ET.ParseError as error:
        require(False, "Invalid app AndroidManifest.xml: " + str(error))
require('include(":bootstrap")' in settings_text, "Bootstrap module is not included")

for path in (bootstrap_build, bootstrap_manifest, bootstrap_activity):
    require(path.exists(), "Missing bootstrap file: " + str(path.relative_to(ROOT)))

bootstrap_build_text = (
    bootstrap_build.read_text(encoding="utf-8")
    if bootstrap_build.exists()
    else ""
)
for required in (
    "enableKotlin = false",
    'namespace = "io.jarvis.mobile.bootstrap"',
    'applicationId = "io.jarvis.mobile.bootstrap"',
    "compileSdk = 37",
    "minSdk = 26",
    "targetSdk = 37",
    "versionCode = 1",
    'versionName = "0.1.0-bootstrap"',
):
    require(
        required in bootstrap_build_text,
        "Bootstrap build contract changed unexpectedly: " + required,
    )

bootstrap_manifest_text = (
    bootstrap_manifest.read_text(encoding="utf-8")
    if bootstrap_manifest.exists()
    else ""
)
if bootstrap_manifest_text:
    try:
        bootstrap_root = ET.parse(bootstrap_manifest).getroot()
        bootstrap_android_ns = "{http://schemas.android.com/apk/res/android}"
        bootstrap_application = bootstrap_root.find("application")
        bootstrap_permissions = bootstrap_root.findall("uses-permission")
        bootstrap_services = (
            bootstrap_application.findall("service")
            if bootstrap_application is not None
            else []
        )
        bootstrap_providers = (
            bootstrap_application.findall("provider")
            if bootstrap_application is not None
            else []
        )
        bootstrap_activities = (
            bootstrap_application.findall("activity")
            if bootstrap_application is not None
            else []
        )
        require(
            not bootstrap_permissions,
            "Bootstrap must not request Android permissions",
        )
        require(
            not bootstrap_services and not bootstrap_providers,
            "Bootstrap must not declare services or providers",
        )
        require(
            len(bootstrap_activities) == 1
            and bootstrap_activities[0].attrib.get(
                bootstrap_android_ns + "name"
            ) == ".MainActivity"
            and bootstrap_activities[0].attrib.get(
                bootstrap_android_ns + "exported"
            ) == "true",
            "Bootstrap must expose only its launcher MainActivity",
        )
    except ET.ParseError as error:
        require(False, "Invalid bootstrap AndroidManifest.xml: " + str(error))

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
require(
    "./gradlew --no-daemon --stacktrace :bootstrap:assembleDebug" in workflow_text,
    "CI bootstrap build must use the repository Gradle wrapper",
)
require(
    "bootstrap-ci.log" in workflow_text
    and "JarvisMobile-bootstrap-gradle-log" in workflow_text
    and "if: always()" in workflow_text
    and "set -o pipefail" in workflow_text,
    "CI must preserve the real bootstrap Gradle exit status and log when a runner executes",
)
require(
    "bash scripts/verify_bootstrap_apk.sh" in workflow_text,
    "CI must verify the produced bootstrap APK contract before upload",
)
require(
    "./gradlew --no-daemon --stacktrace :app:assembleDebug" in workflow_text,
    "CI full app build must use the repository Gradle wrapper",
)
require(
    "continue-on-error: true" not in workflow_text,
    "Full app compile must fail the workflow honestly",
)

devcontainer_text = (
    devcontainer.read_text(encoding="utf-8")
    if devcontainer.exists()
    else ""
)
android_setup_text = (
    android_setup.read_text(encoding="utf-8")
    if android_setup.exists()
    else ""
)
local_bootstrap_text = (
    local_bootstrap.read_text(encoding="utf-8")
    if local_bootstrap.exists()
    else ""
)
verify_bootstrap_text = (
    verify_bootstrap.read_text(encoding="utf-8")
    if verify_bootstrap.exists()
    else ""
)
runtime_build_text = (
    runtime_build.read_text(encoding="utf-8")
    if runtime_build.exists()
    else ""
)

devcontainer_json = {}
if devcontainer_text:
    try:
        devcontainer_json = json.loads(devcontainer_text)
    except json.JSONDecodeError as error:
        require(False, "Invalid devcontainer.json: " + str(error))

container_env = devcontainer_json.get("containerEnv", {})
require(
    container_env.get("ANDROID_SDK_ROOT") == "/workspaces/.android-sdk"
    and container_env.get("ANDROID_HOME") == "/workspaces/.android-sdk",
    "Devcontainer must expose a stable Android SDK root",
)
require(
    devcontainer_json.get("postCreateCommand")
    == "bash .devcontainer/setup-android.sh",
    "Devcontainer must install Android SDK during postCreate",
)

for shell_script in (android_setup, local_bootstrap, verify_bootstrap):
    require(shell_script.exists(), "Missing shell build helper: " + str(shell_script.relative_to(ROOT)))
    if shell_script.exists():
        check = subprocess.run(
            ["bash", "-n", shell_script.relative_to(ROOT).as_posix()],
            cwd=ROOT,
            capture_output=True,
            text=True,
            check=False,
        )
        require(
            check.returncode == 0,
            "Shell syntax error in "
            + str(shell_script.relative_to(ROOT))
            + ": "
            + check.stderr.strip(),
        )
require(
    'TOOLS_VERSION="15859902"' in android_setup_text,
    "Codespaces Android command-line tools version changed unexpectedly",
)
require(
    'TOOLS_SHA256="4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583"'
    in android_setup_text,
    "Codespaces Android command-line tools checksum changed unexpectedly",
)
require(
    "--retry-all-errors" in android_setup_text
    and "--retry 8" in android_setup_text,
    "Codespaces SDK download must retry transient network failures",
)
require(
    '"platforms;android-37.0"' in android_setup_text
    and '"build-tools;36.0.0"' in android_setup_text,
    "Codespaces setup must install the project Android platform/build tools",
)
require(
    'SDK_ROOT="' in local_bootstrap_text
    and "ANDROID_SDK_ROOT" in local_bootstrap_text
    and "ANDROID_HOME" in local_bootstrap_text
    and "/workspaces/.android-sdk" in local_bootstrap_text,
    "Local bootstrap build must recover the Android SDK root itself",
)
require(
    'export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"'
    in local_bootstrap_text,
    "Local bootstrap build must restore sdkmanager/platform-tools PATH",
)
require(
    "python3 scripts/validate_build_doctor.py" in local_bootstrap_text,
    "Local bootstrap build must run Build Doctor first",
)
require(
    "command -v javac" in local_bootstrap_text
    and '"javac 17"' in local_bootstrap_text
    and "java.specification.version" in local_bootstrap_text,
    "Local bootstrap build must require a full JDK 17 runtime/compiler before Gradle",
)
require(
    ":bootstrap:assembleDebug" in local_bootstrap_text,
    "Local build script must build the bootstrap APK",
)
require(
    "bash scripts/verify_bootstrap_apk.sh" in local_bootstrap_text,
    "Local bootstrap build must verify the produced APK contract",
)
require(
    "bootstrap-last.log" in local_bootstrap_text
    and "PIPESTATUS[0]" in local_bootstrap_text,
    "Local bootstrap build must preserve the Gradle failure log and exit status",
)
require(
    'export JARVIS_BUILD_REF="$(git rev-parse HEAD)"' in runtime_build_text,
    "Runtime owner-bound build must stamp the exact git HEAD into the APK",
)

for required in (
    "apksigner",
    "apkanalyzer",
    "manifest application-id",
    "manifest permissions",
    "io.jarvis.mobile.bootstrap",
    "0.1.0-bootstrap",
):
    require(
        required in verify_bootstrap_text,
        "Bootstrap APK verifier contract changed unexpectedly: " + required,
    )

if errors:
    print("\n".join(errors), file=sys.stderr)
    raise SystemExit(1)

print("Build doctor OK")
