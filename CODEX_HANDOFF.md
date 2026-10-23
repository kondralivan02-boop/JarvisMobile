# JarvisMobile — current Codex handoff

> **Architecture link audit / 23.10.2026:** [Verified source-level map of Jarvis Lab connections and missing links](docs/architecture/JARVIS_LAB_LINK_AUDIT_20261023.md). Read together with the foundational architecture *before* changing any modules. Its statuses are INSPECTED, not a new build/device PASS. L-05 STOP/receipt finalization is a confirmed code-level issue.

> **REQUIRED FIRST READ (applies to Work and Codex):** [Jarvis Lab foundational neural-link architecture](docs/architecture/JARVIS_LAB_FOUNDATIONAL_NEURAL_LINK_PRINCIPLES.md). This is the owner's defining product principle: **ONE agent**, addressable reciprocal/feedback-linked functional areas, own neural weights gradually integrated, Cognitive Core as one area (NOT second full AI), independent native Android evidence and minimal A52 overhead. Work/Codex use must be explicitly authorized by owner. No self-delegation, no GitHub Actions.

> **Продуктовое решение владельца от 18.10.2026:** [docs/JARVIS_LAB_PRODUCT_DIRECTION.md](docs/JARVIS_LAB_PRODUCT_DIRECTION.md). Это контрольная точка развития **Jarvis Lab**: локальный агент для управления устройством; собственная компактная специализированная модель; OpenAI сохраняется как отключаемый облачный провайдер; приоритет — рабочий релиз. Документ не заменяет технические правила, тесты или текущий код.

Updated: 2026-10-10

## Current JarvisLab PR #10: build blocker fixed, Android build pending

- Task-specific working branch: `fix/voice-wake-boundaries-20261010` (Draft PR #10). Routine stabilization guidance for `feature/runtime-self-test` below still applies to other tasks.
- Source/test correction checkpoint: `f8057b8429bb761aa03ff8621d8a7c24f0b5ae96` (this handoff update adds one documentation commit).
- A real host Kotlin compile reproduced `unresolved reference: VoiceWakePhrase`: `VoiceStopPhrases.kt` now depends on `VoiceWakePhrase.kt`, but `scripts/test_voice_cancellation.py` omitted it from its `sources` array. Both original source blobs matched GitHub by Git SHA-1.
- **FIXED IN CODE**: added `VoiceWakePhrase.kt` to that JVM compiler list, plus a source-dependency contract in `scripts/validate_lab_integration.py`.
- **HOST JVM VERIFIED**: the unchanged six source/test files were checked against GitHub blob hashes; Kotlin 1.9.0 / Java 21 compiled and ran `VoiceCancellationJvmTest` successfully: stop=9, ordinary=5, cancellation scenarios=5, PASS. This checks the Kotlin JVM portion, not the complete Android Gradle build or full Python validator suite.
- **NOT BUILT / NOT DEVICE-VERIFIED**: no Android SDK/Gradle in the present chat runner; `git ls-remote` fails because github.com cannot resolve from its command-line network. The GitHub connector can still read and commit files but cannot launch Codex jobs.
- **NEXT CODEX STEP**: fetch the current tip of this specific branch, read `AGENTS.md` and `DEVELOPMENT_RULES.md`, run `git diff --check`, then `bash scripts/build_lab.sh` in Codex with its provisioned Android SDK. Record full static/JVM/Gradle outputs, signature and APK SHA-256 only if they really exist. If a suite fails, fix and rerun without touching `main` or the stable APK. No GitHub Actions.
- **DEVICE FOLLOW-UP**: after successful APK, check voice wake, `ERROR_NO_MATCH(7)`, direct and greeting-prefixed STOP, camera consent, and confirmed-action error handling. No device outcome has been observed for this branch.


## Start here

Repository: `kondralivan02-boop/JarvisMobile`

Working branch: `feature/runtime-self-test`

Read, in order:

1. `AGENTS.md`
2. `DEVELOPMENT_RULES.md`
3. `PROJECT_STATE.json`
4. this file

Do not switch routine stabilization work to `main` or `stabilize/first-apk`.



## 2026-10-08 read-only review and focused fixes

Latest UI code checkpoint after review: `e6d735c6a32294795f1501944dfc94076bbebb7e` (UNBUILT, no new APK).
Reviewed `MainActivity.kt`, `VoiceController.kt`, `VoiceForegroundService.kt`, UI and voice lifecycle validators, security calls and runtime gates.
- 41/41 selected source contracts passed on pre-review code.
- Found and fixed routine OpenAI sign-in messages polluting an empty conversation.
- Found and fixed synchronous Android start/stop service exception handling and visible error state.
- Found and narrowed a voice-mode stop transition gap: while the foreground service is stopping, one-shot mic is gated, with bounded UI state recheck.
- 16/16 selected post-change source checks passed.
- Source presence checks do NOT prove Android behavior. GitHub cannot run the real device. No Gradle or full repository Python validator suite was run in this review.

**Mandatory next steps in Codex Android build environment:** read repository rules, run `git diff --check`, `bash scripts/build_runtime_self_test.sh`, verify apksigner and owner-bound APK SHA-256; do not use GitHub Actions; do not mark the new UI device-tested without installing the new signed APK. After update, enable JarvisAccessibilityService and check Self-Test PASS.

**New Samsung regression cases:**
1. New conversation starts with `Чем могу помочь?`, signing in does not create service/identity bubbles; model selection remains accessible in Settings.
2. Voice start then stop, quick repeated taps during shutdown, then one-shot mic: never start competing recognizers; the main button reflects the real foreground service.
3. Rejected microphone permission or failed voice service start leaves UI usable, not stuck at `Остановить голос`.
4. Voice recognition `ERROR_NO_MATCH(7)` backoff, explicit cancellation, and OwnerGate unchanged.

## 2026-10-08 build-verified voice cancellation checkpoint

Exact build-verified HEAD: `0eb89aa8254d4870b4703d1e49924eef71d8e66e`.

Codex completed the authoritative Android build: validators 17/17 PASS plus voice cancellation static PASS; refresh JVM 23/23 PASS; voice JVM 5 cancellation scenarios PASS; Gradle BUILD SUCCESSFUL in 19s; APK size 1,234,303 bytes; SHA-256 `d75969b73c67345f9fcbaebed3c33e0ef4be7d0f4ae64960b35485b44d7e41b6`; apksigner v2 PASS with one signer. Artifact name: `JarvisMobile-0eb89aa.apk`.

This is build verification only. Samsung runtime verification is still pending. After installation, re-enable JarvisAccessibilityService before observed-screen conclusions. Test stop-during-processing, TTS self-listening suppression, and duplicate Voice mode start behavior.

## 2026-10-08 latest source and JVM test checkpoint

Latest unbuilt voice-cancellation source/test head: `aacd0a50a09c715d15b8c4133da3aa621b8a77ca`.

- `2fb1ddb`: fix missing closing brace in `VoiceStopPhrases.kt` (found by checking actual GitHub source against Kotlin compilation).
- `7c8b72f`: expand deterministic JVM cancellation scenarios to 5: cancel before first dispatch; cancel between actions; cancel while network is in flight; stop follow-up action after an already completed dispatch; suppress stale replies.
- `e1edf72`: capture uncaught worker-thread test exceptions and fail the JVM tests.
- `3522cf1`: source validator rejects truncated stop-phrase object.
- `aacd0a5`: block SpeechRecognizer while Jarvis TTS is speaking and make Voice mode start idempotent; lifecycle validator enforces both.

Execution in this chat's separate JDK 21/Kotlin container (NOT an Android SDK environment): source files verified by matching Git blob SHAs to current GitHub; actual Kotlin compiler and JVM test passed; 50 consecutive JVM runs with 0 failures. 15/15 additional read-only source integration predicates passed, but the full repository validator suite was NOT executed here. Android Gradle build, apksigner and new device APK are NOT VERIFIED (no Android SDK 37 or JDK 17 in this container). GitHub Actions quota remains unavailable. Run the repository's `bash scripts/build_runtime_self_test.sh` in the prepared Android environment with the authorized local owner-binding values, and only then attempt a Samsung install/regression.

Important: JVM tests use fake action workers and do not demonstrate that Android SpeechRecognizer will reliably capture stop utterances while handling audio focus, TTS and microphone lifecycle on the Samsung A52. No already-dispatched action can be reversed.

## 2026-10-08 priority handoff: unbuilt voice cancellation code

Build latest `feature/runtime-self-test` HEAD. Code-through-tests baseline: `70902be55f092722c00f07a2f488e6ab1412a3de`. Subsequent commits may be documentation only.

Voice/chat-mic cancellation is now wired to a shared atomic epoch; background recognition attempts to hear exact stop commands during processing; confirmation path and stale UI/TTS callbacks have guards. New `scripts/test_voice_cancellation.py` runs static source contracts, and when available, JVM Kotlin fake-executor scenarios. **Do not call this Android/device-verified.** Last installed APK remains d7421e8. Local environment lacked Android SDK and could not resolve dl.google.com.

Read `CODEX_BUILD_CHECKPOINT.md` for the new voice interruption issue, build requirements, known cancellation and microphone limitations. Before all phone regressions re-enable JarvisAccessibilityService if necessary.

## 2026-10-07 current checkpoint

The verified d7421e8 APK is installed on the Samsung Galaxy A52. The 22:31:20 Self-Test confirms the exact d7421e8 build, Notification Listener PASS, OpenAI session PASS, OwnerGate AUTHORIZED, no 429s, and healthy runtime load (84 MB PSS, 6 MB heap, low_memory=false, agent_busy=false). Accessibility is currently NOT_CONFIGURED, so observed-screen regressions must wait until it is re-enabled.

After that verified APK, the branch gained runtime copy ergonomics:
- runtime message bubbles can be long-pressed to copy their exact visible text;
- an explicit `Копировать ошибку` control copies the latest ERROR/FAIL/BLOCKED/NOT_CONFIGURED/UNVERIFIED/security diagnostic;
- the UI validator now enforces this contract.

Latest code head for those changes is `a456b35f18708fc49a9d25baecc1abc351510ab0`. It is not yet Gradle/build/device verified. Build the latest branch tip before expecting the new copy control on the phone.

## 2026-10-07 post-d878 device-regression checkpoint

Before building, also read `CODEX_BUILD_CHECKPOINT.md`. It is the authoritative short build contract for the current branch tip.

The current branch contains two device-driven fixes after d878:
- full executed Android action history is carried into planner follow-up rounds so completed steps are not repeated;
- app/notification launch verification polls Accessibility for up to 2.5 seconds in 120 ms intervals instead of trusting one early sample.

Do not weaken `MAX_ANDROID_ACTIONS = 4`. The observed four-action stop was correct; the planner context was wrong.

Do not classify the photo-negation flow as device-verified from d878. Both camera commands stopped before any shutter action because app-launch verification failed.

## 2026-10-07 pre-build stabilization package

The latest code package prepared for executable verification is descended from:

`5ca268aec38ac7947a9b48a1b8d583d3f872f1ce`

A subsequent documentation/state commit updates `PROJECT_STATE.json`. Build the **latest** `feature/runtime-self-test` HEAD after `git pull --ff-only`; do not pin the build to the code-package ancestor above.

This package contains the previously reviewed C1-C13 stabilization work plus follow-up corrections found during static self-audit:

- semantic click safety now includes observed Accessibility context for both text and view-id targets;
- app/notification package verification parses exact `|pkg=...` tokens from the actual Accessibility summary format instead of substring matching;
- explicit photo authorization rejects locally negated requests and can still recognize a later non-negated request in the same utterance;
- voice and UI command generations invalidate stale in-flight command publication after Voice Stop, service destruction, New Chat, or activity destruction;
- attachment selection uses a generation guard so an older reader cannot overwrite a newer selection;
- OpenAI refresh uses a dedicated single-flight lock so token HTTP/JWKS work does not hold the TokenVault storage lock;
- refresh completion refuses to overwrite a newer persisted session;
- final truthfulness preserves any earlier Android action failure across later planner rounds;
- dispatch-only settings/calendar/SMS/call/alarm/timer results cannot be upgraded to model-authored success claims;
- TTS initialization/speak failure recovers the listen loop and stale utterance callbacks are generation-bound;
- notification removal history is TTL/cap bounded;
- accepted OAuth callback socket reads have a timeout;
- PdfRenderer construction failure closes its ParcelFileDescriptor;
- validators were updated for these contracts, including fixes to two validator mistakes found during static review.

Important: none of these new changes are yet Gradle/JVM/validator verified on the current branch. Treat them as **COMMITTED + INSPECTED**, not TESTED or BUILT.

One architectural follow-up is intentionally **not** claimed solved: confirmation is not yet cryptographically/immutably bound to a target snapshot across an arbitrary screen change between prompt and execution. Do not silently mark that closed.

### First executable pass

Run exactly:

```bash
git switch feature/runtime-self-test
git pull --ff-only
git diff --check
bash scripts/build_runtime_self_test.sh
```

Do not skip a failing validator. If a validator itself is broken, fix the concrete validator defect first, then rerun the same entrypoint.

After BUILD SUCCESSFUL, report the exact build HEAD and only then produce/use the APK for device regression.

## Current objective

Runtime stabilization on the real Samsung Galaxy A52 / Android 14 test device.

The latest installed build-verified APK is:

`d7421e8e1bcdb8d084e6bc13cff4343ea33e9435`

with SHA-256:

`09e6a0128c5992b62ea39912772a7a4bca6b51de5d297f2ec44a0be8bd601bde`

That APK was installed on the Samsung Galaxy A52 and confirmed:
- Accessibility connected;
- Notification Listener connected;
- OwnerGate AUTHORIZED;
- local flashlight fast path PASS;
- runtime stayed around ~92–95 MB PSS with no low-memory signal;
- no 429s were observed during the latest device runs.

It also exposed two concrete runtime regressions that are fixed only in newer, unbuilt branch commits:
- a multi-step Home -> Recents flow repeated Home and exhausted the four-action budget because planner follow-up rounds only carried the immediately previous result;
- Camera launch dispatch was followed by an early UNVERIFIED_APP_OPEN because package verification sampled Accessibility too soon.

Cold-start VKX playback is now deliberately deferred. Do not spend time on app-specific playback fallback unless it becomes a priority again.

Additional real-device results on the verified APK:
- a single request `Открой камеру и сделай снимок` completed as a multi-step agent flow;
- an unrecognized coordinate tap correctly stopped at local confirmation;
- after `подтверждаю`, the camera actually took the photo;
- a five-action request stopped after four model/action rounds and did not execute the fifth action;
- Self-Test reached `commands=11 last_requests=4 max_requests=4 rate_limits_429=0`;
- latest observed runtime load was about 84 MB PSS, 9 MB heap, no low-memory condition.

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
- keep a hard budget of 4 executed Android actions per command;
- reserve one extra planner round only for completion verification after those actions;
- if that final round requests another action, stop locally before executing it.

Relevant new validators:
- `scripts/validate_local_fast_path.py`
- `scripts/validate_rate_limit_policy.py`
- `scripts/validate_agent_step_budget.py`

Refresh JVM tests were extended to verify typed 429 propagation across proactive-refresh and 401-refresh paths.

## Notification hardening awaiting build verification

The current branch now also hardens notification actions:

- notification summaries expose `clearable=true/false`;
- dismiss refuses non-clearable ongoing notifications;
- dismiss is not reported successful until the target notification key disappears from the active set;
- open_notification now reports only that Android accepted the content intent; the planner must inspect the observed screen before claiming the notification actually opened;
- immediate duplicate relaunch of the same successfully opened app is suppressed, preventing the camera flow from wasting an Android-action slot by reopening Camera twice.

New validators:
- `scripts/validate_notification_contract.py`
- `scripts/validate_agent_navigation.py`

## Latest device findings after 47f268a8 build

Real-device notification testing exposed two truthfulness gaps:

- `open_notification` could still produce a model success claim after only dispatching the notification `contentIntent` when Accessibility was disabled, so there was no observed-screen evidence.
- `dismiss_notification` could ask for confirmation even when the target notification had disappeared or was no longer uniquely resolvable by the time of execution.

Fixes now on the branch:

- risky notification dismissal is preflighted before confirmation; missing, ambiguous or non-clearable targets stop before the confirmation prompt;
- notification open completion is locally gated on observed Accessibility screen data containing the target package; if Accessibility is unavailable or the target package is not observed, Jarvis reports the open as unverified instead of claiming success;
- notification validator now enforces both behaviors.

Current branch must be rebuilt before these fixes can be tested on-device.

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
7. Verify a four-action task can use the reserved final planner round to report completion instead of falsely reporting a step-limit failure.
8. Verify a five-action task executes no more than four Android actions; the fifth must be blocked locally.
9. Verify confirmation-only turns no longer render an empty assistant bubble.
10. If a 429 is observed, capture the exact action/result telemetry. There must be no immediate vision-to-no-vision duplicate request.
11. Continue notification open/dismiss, SMS compose, calls with confirmation, Screen Vision, and multi-step agent stress tests.

## Safety invariants

- OwnerGate remains mandatory for Android actions.
- High-impact actions remain locally confirmation-gated.
- Password fields remain redacted and non-typable automatically.
- Do not weaken Android restricted settings or security protections.
- Do not commit tokens, OpenAI credentials, signing material, or owner-binding secrets.
- Do not claim success from dispatch alone; require runtime/device evidence.
