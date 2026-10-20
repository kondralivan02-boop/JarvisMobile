#!/usr/bin/env bash
set -euo pipefail

# Independent Android package, never install or overwrite the stable app.
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export ANDROID_HOME="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$PATH"
export JARVIS_BUILD_REF="$(git rev-parse HEAD)"

echo "== Lab static contracts =="
python3 scripts/validate_lab_variant.py
python3 scripts/validate_lab_local_authority.py
python3 scripts/validate_shared_agent_runtime.py
python3 scripts/validate_confirmation_lifecycle.py
python3 scripts/validate_lab_integration.py
python3 scripts/validate_intent_layer.py
python3 scripts/validate_runtime_diagnostics.py
python3 scripts/validate_camera_flow.py
python3 scripts/validate_build_doctor.py
python3 scripts/validate_security_contract.py
python3 scripts/validate_operation_authority.py
python3 scripts/validate_action_contract.py
python3 scripts/validate_voice_lifecycle.py
python3 scripts/validate_user_wake_name.py
python3 scripts/validate_hearing_integration.py
python3 scripts/validate_voice_startup.py

# Cancellation integration checks are mandatory even on hosts without kotlinc.
# Their optional JVM scenario set reports SKIP explicitly if kotlinc is missing.
echo "== Voice cancellation contract and JVM scenarios =="
python3 scripts/test_voice_cancellation.py

# Codex, not GitHub Actions, runs host suites for action intent, task evidence,
# one-time approvals and voice wake/stop matching before any Lab APK is assembled.
echo "== Lab host Kotlin/JVM regression suites =="
if command -v kotlinc >/dev/null 2>&1 && command -v java >/dev/null 2>&1; then
    bash scripts/test_intent_layer_jvm.sh
    bash scripts/test_lab_local_authority_host.sh
    bash scripts/test_android_operation_authority_host.sh
    bash scripts/test_voice_local_only.sh
    python3 scripts/test_lab_privacy_accessibility.py
    python3 scripts/test_lab_outside_action_overlay.py
    bash scripts/test_runtime_presentation.sh
    python3 scripts/test_camera_app_names.py
    bash scripts/test_task_evidence_ledger.sh
    bash scripts/test_confirmation_ticket_gate.sh
    bash scripts/test_voice_wake_phrase.sh
    bash scripts/test_operation_failure_diagnostic.sh
    bash scripts/test_operation_preflight.sh
    bash scripts/test_voice_startup_trace.sh
    bash scripts/test_hearing_engine.sh
    bash scripts/test_hearing_warmup.sh
    bash scripts/test_cognitive_android_volume_jvm.sh
    bash scripts/test_cognitive_android_torch_jvm.sh
    bash scripts/test_task_context_v0_jvm.sh
    bash scripts/test_clarification_meaning_jvm.sh
    bash scripts/test_voice_clarification_shadow_jvm.sh
    bash scripts/test_cloud_no_action_reply.sh
else
    echo "SKIP: host Kotlin/JVM regression suites (kotlinc/java unavailable); Android Gradle compilation still required"
fi

echo "== Build isolated Jarvis Lab (does not assemble stable debug app) =="
./gradlew --no-daemon --stacktrace :app:assembleLab

APK="app/build/outputs/apk/lab/app-lab.apk"
test -f "$APK"
APKSIGNER="$(find "$SDK_ROOT/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
test -n "$APKSIGNER"
"$APKSIGNER" verify --verbose --print-certs "$APK"

# When upgrading an installed Lab, do not silently switch signing keys.
# Pass the previously published Lab APK through JARVIS_LAB_PREVIOUS_APK.
if [[ -n "${JARVIS_LAB_PREVIOUS_APK:-}" ]]; then
    bash scripts/verify_lab_update.sh "$JARVIS_LAB_PREVIOUS_APK" "$APK"
fi

APK_ANALYZER="$(find "$SDK_ROOT" -type f -name apkanalyzer | head -n 1)"
test -n "$APK_ANALYZER"
PACKAGE_ID="$("$APK_ANALYZER" manifest application-id "$APK" | tr -d '\r\n')"
[[ "$PACKAGE_ID" == "io.jarvis.mobile.lab" ]] || {
    echo "Wrong Lab applicationId: $PACKAGE_ID" >&2
    exit 1
}

OUT="${JARVIS_LAB_ARTIFACT_DIR:-artifacts/lab}"
mkdir -p "$OUT"
cp "$APK" "$OUT/JarvisLab.apk"
sha256sum "$OUT/JarvisLab.apk" | tee "$OUT/JarvisLab.sha256"
echo "LAB PACKAGE: $PACKAGE_ID"
echo "LAB APK: $OUT/JarvisLab.apk"
echo "LAB MODE: LOCAL_APP; no device fingerprint or OpenAI account binding"
