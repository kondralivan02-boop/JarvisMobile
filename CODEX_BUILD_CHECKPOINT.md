# Codex build checkpoint

Status: READY_FOR_EXECUTABLE_VERIFICATION

Branch: `feature/runtime-self-test`

Expected branch HEAD before Codex starts: `2feb0422ba172b7e00271974fe45920e5c483ea4`

Last device-tested APK build:
`d878d553ce37c11e854dde38a1badd70a4412bed`

Last device-tested APK SHA-256:
`08feb3dde0441614eb2fd2023e21ae4ce7fb8a8e568aea48aabd11a429505f36`

The current branch tip contains two post-device-regression fixes that are intentionally **not yet built**:

1. carry executed Android action history across planner rounds so completed steps are not repeated until the four-action budget is wasted;
2. poll Accessibility for a bounded 2.5 s transition window after app/notification launch instead of judging success from one early screen sample.

These fixes were motivated by real Samsung Galaxy A52 tests on d878:
- `вернись на главный экран и открой последнее приложение` executed Home -> Recents -> Tap -> Home and exhausted the action budget;
- both camera commands stopped at `UNVERIFIED_APP_OPEN` immediately after Camera launch dispatch.

Do not classify photo negation or single-shot capture as device-verified from those camera runs because the chain never reached the shutter.

## Required first pass

```bash
git switch feature/runtime-self-test
git pull --ff-only
git rev-parse HEAD
git diff --check
bash scripts/build_runtime_self_test.sh
```

Do not skip validators or JVM refresh tests. Do not weaken `MAX_ANDROID_ACTIONS = 4` to make the failing multi-step test appear successful.

If anything fails, fix only the first concrete validator/compiler/Gradle defect, commit it to `feature/runtime-self-test`, and rerun the same build entrypoint.

## Required report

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

After BUILD SUCCESSFUL, stop. Do not add unrelated features. Device verification is a separate step.
