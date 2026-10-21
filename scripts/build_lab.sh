#!/usr/bin/env bash
set -euo pipefail

[[ -n "${JARVIS_LAB_PREVIOUS_APK:-}" ]] || {
    echo "RELEASE BLOCKED: JARVIS_LAB_PREVIOUS_APK is required; use assembleLab only for an intermediate build" >&2
    exit 3
}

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
python3 tests/test_lab_release_gate.py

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
OUT="${JARVIS_LAB_ARTIFACT_DIR:-.local/releases/$JARVIS_BUILD_REF}"
mkdir -p "$OUT"
FINAL_APK="$OUT/JarvisLab-$JARVIS_BUILD_REF.apk"
python3 scripts/sign_lab_apk.py --apk "$APK" --previous "$JARVIS_LAB_PREVIOUS_APK" \
    --output "$FINAL_APK" --input-sha256 "$(sha256sum "$APK" | cut -d' ' -f1)" \
    --build-ref "$JARVIS_BUILD_REF"
sha256sum "$FINAL_APK"
echo "LAB PACKAGE: io.jarvis.mobile.lab"
echo "LAB APK: $FINAL_APK"
echo "LAB MODE: LOCAL_APP; no device fingerprint or OpenAI account binding"
