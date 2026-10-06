# JarvisMobile — current Codex handoff

Updated: 2026-10-06

## Start here

Repository: `kondralivan02-boop/JarvisMobile`

Working branch: `feature/runtime-self-test`

Read, in order:

1. `AGENTS.md`
2. `DEVELOPMENT_RULES.md`
3. `PROJECT_STATE.json`
4. this file

Do not switch routine stabilization work to `main` or `stabilize/first-apk`.

## Current objective

The first-APK milestone is already past. The current objective is runtime stabilization on the real Samsung Galaxy A52 / Android 14 test device.

Highest-priority open evidence:

- severe phone-wide lag was observed after Jarvis activity;
- named-app cold media start opened VKX but did not start audio while Jarvis could still report success;
- active-session media pause/resume works;
- OpenAI saved-session refresh has passed on the real device;
- a real DNS failure resolving `api.openai.com` was observed separately and must not be mislabeled as an action-engine failure.

## Build path

GitHub Actions is not the current build path. A probe failed before any step received a runner (`runner_id=0`, no steps), so do not spend time debugging Kotlin from that failure.

Use a Codex/remote Linux Android environment.

If Android SDK is missing:

```bash
bash .devcontainer/setup-android.sh
```

The setup script installs the required Android command-line tools, API 37 platform, Build Tools 36.0.0 and platform-tools.

For an owner-bound runtime build, the environment must provide valid 64-hex values for:

```text
JARVIS_OWNER_DEVICE_SHA256
JARVIS_OWNER_ACCOUNT_SHA256
```

Do not print, commit, or persist their values into repository files.

Then run exactly:

```bash
git switch feature/runtime-self-test
git pull --ff-only
git diff --check
bash scripts/build_runtime_self_test.sh
```

Expected successful artifacts:

```text
artifacts/runtime-self-test/app-debug.apk
artifacts/runtime-self-test/app-debug.sha256
build-logs/runtime-self-test-last.log
```

The build script runs the contract validators, Gradle `:app:assembleDebug`, copies the APK, writes SHA-256 and verifies the APK signature.

## Current runtime changes awaiting build/device verification

The current branch contains changes intended to address the observed lag and action truthfulness:

- one shared process-wide `AgentExecutionGate` for UI/voice/confirmed action work;
- Accessibility event subscription reduced to `typeWindowStateChanged`;
- visible conversation bubbles capped at 80;
- passive Self-Test telemetry for process PSS, heap use, system available memory, low-memory state, agent busy state and voice-service state;
- `media_play_app` targeted named-app media action;
- media-session lookup/polling and playback-state verification;
- orchestration no longer accepts planner wording as proof of Android success after an action error;
- confirmation-required paths do not announce success before the confirmed action executes;
- agent truthfulness validator added to the runtime build.

These changes are repository/static evidence only until the current HEAD successfully builds and is installed on the device.

## Contracts

Current expected action surface:

```text
Action classes: 43
parser action types: 43
strict schema action types: 43
```

Relevant validators include:

```text
scripts/validate_action_contract.py
scripts/validate_agent_truthfulness.py
scripts/validate_runtime_performance.py
scripts/validate_runtime_diagnostics.py
scripts/validate_voice_lifecycle.py
scripts/validate_refresh_lifecycle.py
scripts/validate_security_contract.py
scripts/validate_attachment_contract.py
scripts/validate_openai_contract.py
scripts/validate_ui_contract.py
```

A validator PASS is not equivalent to Gradle BUILD SUCCESSFUL or a real-device PASS.

## What to do on build failure

Do not redesign the project. Capture the first concrete validator/compiler/Gradle error, fix only the evidenced problem, and rerun the same build script. Keep the branch.

## Required build report

Return all of the following:

```text
HEAD: <exact sha>
VALIDATORS: <actual results>
GRADLE: BUILD SUCCESSFUL | FAILED
APK: <actual path or NONE>
APK SIZE: <bytes or NONE>
SHA256: <hash or NONE>
APKSIGNER: <actual result or NOT RUN>
FIRST FAILURE: <exact concise error if failed>
```

Never invent missing fields.

## First device test after successful build

Install the produced APK as an update on the test device. Samsung may require Accessibility restricted-setting permission to be re-enabled after a sideloaded update.

Test in this order:

1. Run Self-Test and capture the new `Runtime load` and `Voice mode` lines.
2. Use the phone normally and issue repeated Jarvis commands; determine whether the prior phone-wide lag returns.
3. Fully cold-start/force-stop VKX so no music is already active.
4. Ask Jarvis: `Включи музыку через VKX`.
5. PASS only if actual audio starts and Jarvis reports success truthfully.
6. If it fails, capture the exact action result/error. Do not add a generic fallback until that evidence identifies whether VKX failed to expose a media session, playback failed to enter `STATE_PLAYING`, or another concrete condition occurred.

After those pass, continue with media next/previous, notification open/dismiss, SMS compose, calls with confirmation, Screen Vision, multi-step agent stress, local fast-path/latency, and network/VPN diagnostics.

## Safety invariants

- OwnerGate remains mandatory for Android actions.
- High-impact actions remain locally confirmation-gated.
- Password fields remain redacted and non-typable automatically.
- Do not weaken Android restricted settings or security protections.
- Do not commit tokens, OpenAI credentials, signing material, or owner-binding secrets.
- Do not claim success from dispatch alone; require target-state/runtime/device evidence where applicable.
