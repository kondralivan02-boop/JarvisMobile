# Continue JarvisMobile in Codex / ChatGPT Work

Current active branch:

```text
feature/runtime-self-test
```

Current milestone: validate the performance/media fixes on a real Android build, then install the resulting owner-bound APK on the Samsung Galaxy A52 and re-test runtime behavior.

GitHub Actions are not the build path for this milestone. The account-level Actions runner/subscription limitation can finish a run before any job step starts (`steps=[]`, `runner_id=0`). Use the prepared Codex/remote Android environment instead.

Before editing code, read:

- `DEVELOPMENT_RULES.md`
- `CODEX_HANDOFF.md`
- `PROJECT_STATE.json`
- this file

Do not switch to `main` or `stabilize/first-apk`. Do not rebase or force-push.

## Immediate build checkpoint

The branch now includes a larger 2026-10-07 stabilization package covering action safety, lifecycle cancellation, auth refresh concurrency, truthfulness, attachment races, TTS recovery, OAuth socket bounds, notification-history bounds, and PDF resource cleanup.

Do not rely on the older bullet list below as exhaustive. Read the new top section of `CODEX_HANDOFF.md` and the current `PROJECT_STATE.json`.

The package is intentionally unbuilt in the chat environment. Your first job is executable verification, not redesign.

## Current changes to verify

- process-wide single-flight gate shared by MainActivity and VoiceForegroundService;
- confirmed actions also serialized;
- noisy Accessibility event subscriptions reduced;
- busy UI request no longer discards its pending attachment;
- app labels normalized for names such as `VKX` / `VK X`;
- new `media_play_app` action;
- targeted media playback uses MediaSessionManager, requests explicit PLAY, and verifies `PlaybackState.STATE_PLAYING`;
- planner must not claim successful playback until Android execution confirms it;
- runtime performance contract validator added.

## Build path

Make sure the existing owner fingerprints are present only as environment variables:

```text
JARVIS_OWNER_DEVICE_SHA256
JARVIS_OWNER_ACCOUNT_SHA256
```

Then run exactly:

```bash
git switch feature/runtime-self-test
git pull --ff-only
bash scripts/build_runtime_self_test.sh
```

The script runs the project validators, refresh lifecycle tests, `:app:assembleDebug`, APK signature verification, and SHA-256 generation.

Expected outputs:

```text
artifacts/runtime-self-test/app-debug.apk
artifacts/runtime-self-test/app-debug.sha256
build-logs/runtime-self-test-last.log
```

If the build fails, fix only the concrete compiler/test error, rerun the same script, and keep changes on `feature/runtime-self-test`.

After a successful build, report:

- exact HEAD;
- validator results;
- Gradle BUILD SUCCESSFUL;
- APK path and size;
- APK SHA-256;
- apksigner verification result.

Do not claim the runtime lag or VKX cold-start bug is fixed until that APK is installed and tested on the phone.
