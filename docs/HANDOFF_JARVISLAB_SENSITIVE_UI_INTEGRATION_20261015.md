# JarvisLab Sensitive UI Guard — integration handoff (2026-10-15)

## Baseline and provenance

- Working branch: `security/lab-sensitive-ui-wake-20261015`.
- Parent: `0c8b4b9f33935eb46a04124abc08b8c42d56f9be` from `feature/lab-user-wake-name-20261015` (the owner-bound custom wake-name APK source).
- Ported source/test/validator/handoff files **byte-identically** from `security/lab-sensitive-ui-20261015` at `0b1c0cb9eadc34c5f0604e186ace1dcbabbca676`.
- The two existing files touched by this guard (`ActionEngine.kt`, `JarvisAccessibilityService.kt`) were identical between the custom wake-name branch and the security branch's common ancestor `9b586184fe80b186733860b36ff5a986110cbdf6`. Therefore this port does not overwrite custom wake-name changes.
- `main` and installed APK remain untouched. No branch merge.

## Policy and residual risks

This is an interim fail-closed screen guard. It blocks UI automation and vision on the exact known T-Bank package or accessible password-input screen. It also blocks when screen state is unknown/truncated; Home/Back remain available. It **does not** claim to cover every bank, custom PIN pad, overlay, Android BiometricPrompt or all screenshots; must not auto-enter bank PIN/OTP/password. OwnerGate and CELL OFF/HOLD remain unchanged.

## Required Codex verification (not executed in this chat)

1. Confirm branch HEAD and clean checkout; read `AGENTS.md`, `DEVELOPMENT_RULES.md`, `docs/HANDOFF_JARVISLAB_SENSITIVE_UI_20261015.md`.
2. Run `bash scripts/test_sensitive_ui_guard.sh`, `python3 scripts/validate_sensitive_ui_guard.py`, `python3 scripts/validate_security_contract.py`, the full Lab smoke / voice-wake suites, `git diff --check`.
3. Run `./gradlew :app:assembleLab :app:lintLab` in the prepared Android SDK. Report actual results, APK SHA-256, package and trusted signer; do not use GitHub Actions or expose owner-binding values.
4. Only if all checks pass, publish an additive, uniquely named owner-bound APK to the established GitHub artifact branch and Drive folder. If a mirror fails, report PARTIAL.
5. Android 14 A52 device tests must use a **dummy PIN screen** and fake values, never bank credentials or real banking operations. Confirm deny-on-sensitive-screen, ordinary flashlight and voice wake/STOP still work. After APK install enable `JarvisAccessibilityService`, confirm OwnerGate AUTHORIZED and CELL OFF.

## Status

SOURCE INTEGRATION (commit required) / JVM NOT RUN HERE / ANDROID BUILD NOT RUN / DEVICE NOT RUN.
