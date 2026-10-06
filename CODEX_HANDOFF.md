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

Runtime stabilization on the real Samsung Galaxy A52 / Android 14 test device.

The latest verified APK was built from:

`02a9a4be1253acfe1ac2a2e0f9438ce9ebc5f2fd`

with SHA-256:

`e6fa99446e49a266a6e145c742532a5d7882f3668675b69070d57c506711618a`

That APK passed the current basic device regression:
- Accessibility connected;
- Recents/Home/Notifications PASS;
- flashlight on/off PASS;
- runtime load stayed around ~94–98 MB PSS with no low-memory signal;
- action truthfulness correctly reported named-app media cold-start failure instead of claiming playback success.

Cold-start VKX playback is now deliberately deferred. Do not spend time on app-specific playback fallback unless it becomes a priority again.

## New changes awaiting build verification

The branch now also contains two new stabilization blocks.

### 1. Local fast path

Safe deterministic commands can bypass OpenAI and execute locally:
- flashlight on/off;
- Home;
- Back;
- Recents;
- Notifications.

Both UI and voice surfaces use the same local router and still pass through OwnerGate and the guarded ActionEngine execution path.

Expected result on device:
- lower latency;
- zero OpenAI requests for those local commands.

### 2. OpenAI 429/rate-limit hardening

The previous code could send a vision request, receive an error, then immediately retry without vision. That could amplify an existing rate limit.

The new policy:
- never perform vision -> no-vision fallback for HTTP 429;
- vision fallback is restricted to HTTP 400/415/422 request-shape/image failures;
- read `Retry-After`;
- for retryable temporary 429s, use bounded exponential backoff with jitter;
- do not retry quota/spend/credit exhaustion codes;
- cap rate-limit retries and total wait;
- preserve typed 429 metadata across auth refresh paths;
- count actual action-plan HTTP attempts per command;
- expose the count in the UI and Self-Test OpenAI telemetry;
- temporarily cap the agent loop at 4 model rounds instead of 6.

Relevant new validators:
- `scripts/validate_local_fast_path.py`
- `scripts/validate_rate_limit_policy.py`

Refresh JVM tests were extended to verify typed 429 propagation across proactive-refresh and 401-refresh paths.

## Build path

GitHub Actions is not the current build path.

Use a Codex/remote Linux Android environment.

If Android SDK is missing:

```bash
bash .devcontainer/setup-android.sh
```

For an owner-bound runtime build, the environment must provide valid 64-hex values for:

```text
JARVIS_OWNER_DEVICE_SHA256
JARVIS_OWNER_ACCOUNT_SHA256
```

Do not print, commit, or persist their values into repository files.

Then run:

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

## What to do on build failure

Do not redesign the project.

Take the first concrete validator/compiler/Gradle error, fix only the evidenced problem, rerun the same build script, and continue until either BUILD SUCCESSFUL or one concrete blocker remains.

Do not use GitHub Actions as a substitute build path.

## Required build report

Return:

```text
HEAD: <exact sha>
VALIDATORS: <actual results>
JVM REFRESH TESTS: <actual result>
GRADLE: BUILD SUCCESSFUL | FAILED
APK: <actual path or NONE>
APK SIZE: <bytes or NONE>
SHA256: <hash or NONE>
APKSIGNER: <actual result or NOT RUN>
FIRST FAILURE: <exact concise error if failed>
```

Never invent missing fields.

## Device test after successful build

Install the new APK as an update on the Galaxy A52.

Test in this order:

1. Re-enable Accessibility if Samsung disables restricted settings after the sideloaded update.
2. Run Self-Test.
3. Confirm the new `OpenAI telemetry` line appears.
4. Run these deterministic commands:
   - `Включи фонарик`
   - `Выключи фонарик`
   - `Вернись на главный экран`
   - `Открой последние приложения`
   - `Покажи уведомления`
5. Confirm these use the local fast path and do not consume OpenAI action-plan requests.
6. Run one command that genuinely requires the model and verify the UI reports `SYSTEM: OpenAI requests: N`.
7. If a 429 is observed, capture the exact action/result telemetry. There must be no immediate vision-to-no-vision duplicate request.
8. Continue notification open/dismiss, SMS compose, calls with confirmation, Screen Vision, and multi-step agent stress tests.

## Safety invariants

- OwnerGate remains mandatory for Android actions.
- High-impact actions remain locally confirmation-gated.
- Password fields remain redacted and non-typable automatically.
- Do not weaken Android restricted settings or security protections.
- Do not commit tokens, OpenAI credentials, signing material, or owner-binding secrets.
- Do not claim success from dispatch alone; require runtime/device evidence.
