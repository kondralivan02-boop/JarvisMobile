# Codex build checkpoint

Status: BUILD_VERIFIED_AWAITING_DEVICE_REGRESSION

Branch: `feature/runtime-self-test`

Expected branch HEAD before Codex starts: `750f85ccecd9a8ca9672b377715de2da0c0334e3`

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


## Verified build result

HEAD: `d7421e8e1bcdb8d084e6bc13cff4343ea33e9435`

VALIDATORS: 17/17 PASS

JVM REFRESH TESTS: 23/23 PASS

GRADLE: BUILD SUCCESSFUL

APK SIZE: 1230072 bytes

SHA256: `09e6a0128c5992b62ea39912772a7a4bca6b51de5d297f2ec44a0be8bd601bde`

APKSIGNER: verifies; v2 PASS; 1 signer

Published artifact branch:
`artifact/d7421e8`

Artifact commit:
`70090dc5060a8537d0d58e7eac336b598576d457`

Artifact filename:
`JarvisMobile-d7421e8.apk`

GitHub Release was not created because the Codex `gh` token was invalid. The artifact branch is the download path for this build.

Next status transition requires real-device installation and regression tests. Do not mark DEVICE_VERIFIED before those tests.
