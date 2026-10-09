# Codex handoff: Jarvis Lab first performance APK

Status: **AWAITING ANDROID BUILD**. Prepare a *new isolated Lab APK* for Samsung Galaxy A52. The ChatGPT container ran independent JDK 21 Kotlin/JVM checks for the exact GitHub blobs: VoiceTaskTraceTest PASS; TaskEvidenceLedgerTest PASS. It has **not** run Gradle / Android build / apksigner / device tests.

Repository: `kondralivan02-boop/JarvisMobile` (private)
Branch: `feature/runtime-performance-sampling-20261009`

## Read first

- `AGENTS.md`, `DEVELOPMENT_RULES.md`, `PROJECT_STATE.json`, `CODEX_HANDOFF.md`
- `docs/VOICE_TASK_TRACE.md`, `docs/TASK_EVIDENCE_STAGE2.md`, `docs/RAM_PLUS_PERFORMANCE_PROTOCOL.md`
- Treat the current branch's BuildConfig and Gradle configuration as source of truth. Do **not** copy old checkpoint hashes into new sources.
- Do not modify `main`, `stabilize/first-apk`, or `feature/runtime-self-test`. Do not merge the experimental branch.
- **Do not use GitHub Actions**; the owner's existing workflow is Codex remote Android build, not Actions.

## Exact build scope

Produce only `:app:assembleLab`, package `io.jarvis.mobile.lab`. The separate stable app package `io.jarvis.mobile` must remain installed and untouched. Never run `scripts/build_runtime_self_test.sh` to produce this Lab deliverable: it assembles `app-debug.apk` with the **stable** package.

Lab owner-binding values are environment secrets: `JARVIS_LAB_OWNER_DEVICE_SHA256` and `JARVIS_LAB_OWNER_ACCOUNT_SHA256`. They must be two 64-hex values, provisioned privately from existing approved owner-binding data. Do not print, request in chat, invent, commit or expose them. Missing environment bindings => **BLOCKED**, not a substitute insecure enrollment APK.

## Procedure in Codex

1. Confirm repo permissions, clean checkout, correct branch & latest HEAD. Read project rules.
2. Confirm correct JDK 17 and Android SDK 37/build-tools 36.0.0. If missing, use `.devcontainer/setup-android.sh` per AGENTS.md.
3. Run:
   ```bash
   git switch feature/runtime-performance-sampling-20261009
   git pull --ff-only
   git diff --check
   bash scripts/build_performance_lab.sh
   ```
4. Do not hide validator failures. If any validator fails, report exact command/line/output, fix the minimal bug in this experimental branch and rerun.
5. On success, verify package name (must be `io.jarvis.mobile.lab`), apksigner verification, BuildConfig commit identity and owner binding **without printing secret values**.
6. Compare APK's certificate digest with **installed** Lab's existing signing certificate, if available. Same package with different signer cannot update installed Lab; never recommend an uninstall without explicitly explaining its effect on Lab's data. Do not claim signing continuity without evidence.
7. Return actual artifact file name/path, APK SHA-256, size, exact built commit SHA, toolchain versions, validator & test output, and whether the app was installed/tested. Keep stable app untouched.

## Acceptance on Samsung A52

Before every Accessibility-dependent trial, ensure `JarvisAccessibilityService` and Notification Listener are enabled (Android may disable accessibility after an APK update). Test Self-Test before voice start; then voice start/stop, wake-only phrase, `ERROR_NO_MATCH(7)`, cancel; repeat safe local commands including `Джарвис, выключи фонарик`, compare route/evidence and latency. Report PSS/heap/available memory, STT error deltas, p50/p90 and Android low-memory flag. User states Samsung RAM Plus **+4 GB** enabled; that setting is not proof of performance gain. Do not alter RAM Plus without explicit user direction. Device test is separate from successful Gradle assembly.

## Deliverable truth requirements

- `INSPECTED`: source files actually read
- `TESTED`: validators/Kotlin tests actually run, output captured
- `BUILT`: Gradle produced Lab APK and signature/package validated
- `DEVICE_VERIFIED`: installed and tested on Samsung A52, evidence collected

Anything short of `BUILT` is **not** an APK release.
