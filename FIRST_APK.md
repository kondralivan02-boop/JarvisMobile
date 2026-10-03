# First APK stabilization

For migration/continuation context, read `CODEX_HANDOFF.md` and `PROJECT_STATE.json` first.

This branch is intentionally build-first.

## Goal

Produce and install one minimal Android APK before adding any more agent features.

## Build order

1. Verify the Gradle 9.6 wrapper JAR and distribution checksum.
2. Build `:bootstrap:assembleDebug`.
3. Upload/install `bootstrap-debug.apk` and verify it starts on the target phone.
4. Only after bootstrap succeeds, run the full-app contract checks.
5. Compile `:app:assembleDebug` and fix compiler errors from real logs.
6. Reintroduce/test agent features incrementally.

## Current external blocker

GitHub Actions jobs are being created but fail before any job step starts
(`steps = null`). No repository code, Gradle command, or bootstrap source is
executed in those failed runs.


### Fresh runner probe — 2026-10-03

A one-shot branch push trigger was temporarily enabled and immediately refrozen after the probe.

- workflow run: `37151529021`
- probe commit: `5b83296aab89ff43eeff7bde1ff493a10b10549a`
- result: `failure`
- job: `111286248565`
- job steps: `null`
- artifacts: none
- elapsed before failure: about 4 seconds

This confirms the current stabilization code still does not reach Checkout/Gradle on GitHub-hosted Actions. The branch push trigger is disabled again to avoid wasting runs.

## Independent build path

The repository contains a private Codespaces/devcontainer setup:

- JDK 17
- Android command-line tools 15859902
- Android API 37
- Build Tools 36.0.0
- Platform Tools
- SHA-256 verification for the Android command-line tools

Inside that environment:

```bash
bash scripts/build_bootstrap_local.sh
```

The expected first artifact is:

```text
bootstrap/build/outputs/apk/debug/bootstrap-debug.apk
```

## Static pre-build audit

Current stabilization audit status: PASS.

- Action contract: 42 Action classes / 42 parser types / 42 strict-schema types.
- Security contract: password redaction, risky-click confirmation, foreground-service declarations, single MediaProjection VirtualDisplay, enrollment action lock all verified.
- Attachment contract: SAF-only access, no broad storage permission, text/image/PDF bounds verified.
- UI contract: mobile message layout, composer controls and local New Chat state verified.
- Build doctor: Gradle 9.6 wrapper/distribution checksums, bootstrap module, wrapper-based build order verified.
- Fixed a Kotlin/Java interop compile risk in ContactResolver by using direct ContactsContract.CommonDataKinds.Phone static members.
- Enrollment builds now allow ChatGPT text/voice smoke testing while Android actions remain disabled until owner-lock.
- Voice command timeout and MediaProjection setSurface stabilization fixes are included.

No Android compiler log exists yet because GitHub-hosted jobs still fail before their first step and the current local environment cannot obtain the Android SDK.

## Latest build-path verification

Verified on working branch at commit `88938af64895`:

- Gradle wrapper SHA-256 matches the pinned official value.
- Gradle 9.6 distribution checksum remains pinned.
- AGP 9.4.1 / built-in Kotlin invariants are enforced.
- devcontainer JSON is now parsed by Build Doctor instead of checked only as raw text.
- `.devcontainer/setup-android.sh` and `scripts/build_bootstrap_local.sh` are syntax-checked with `bash -n` by Build Doctor.
- SDK path fallback is self-contained in the local bootstrap script.
- Direct Android SDK download remains blocked in the current chat container; no SDK is present in system packages or local caches.
- GitHub Actions runner remains an external blocker when jobs fail before their first step.


## Latest stabilization fixes

- OAuth loopback callback now accepts only `GET /auth/callback`; JVM smoke test passed with `LOOPBACK_CALLBACK_TEST_OK`.
- Enrollment mode now explicitly tells the user when an Android action was not executed.
- Confirmed risky Android actions re-check owner authorization at confirmation time.
- Voice mode reloads the persisted ChatGPT session before command/confirmation authorization, preventing stale-session control.
- Local bootstrap build runs Build Doctor before Gradle.
- Build Doctor now parses the app manifest and verifies required component source files.

## Freeze rule

Until the first APK is installed and launched, do not add new product features
to this branch.

## Work continuation — 2026-10-04

The older statements above saying that no usable Android SDK/build attempt existed are historical and are superseded by this section.

Verified in the prior Work session:

- Gradle 9.6.0 was downloaded and matched the pinned SHA-256.
- Android command-line tools 15859902 were fully downloaded and matched the pinned SHA-256.
- SDK Manager exposed the platform as `platforms;android-37.0`, not `platforms;android-37`.
- Android Platform 37.0, Build Tools 36.0.0 and Platform Tools were installed.
- A full Temurin JDK 17.0.20.1 was installed and `javac -version` succeeded.
- A real `:bootstrap:assembleDebug` run reached Android bootstrap resource-processing tasks and then exited with code 1.
- The final failure line was not recovered before the temporary Work environment ended, so no cause is guessed here.
- No bootstrap APK has been proven to exist yet.

Repository stabilization after that session:

- commit `2eafef732fb40315e7e33cbdff31662c9dbd63a7` corrected the SDK package/path contract to `android-37.0` in devcontainer, CI, local build helper and Build Doctor;
- commit `99b71e90b55f18ea1c1dfecdd4447b8f4f21ad95` made the local bootstrap helper preserve the Gradle failure log at `build-logs/bootstrap-last.log` while keeping the real Gradle exit status.

Current next step: run `bash scripts/build_bootstrap_local.sh` in a working Android build environment, inspect the preserved log, and fix only the confirmed failure.

## Bootstrap build hardening — 2026-10-04

Additional build-only stabilization is now committed without adding product features:

- `7a05763384fd69444d5c5c12cde9146b0bb26876`: local build now requires a full JDK 17 compiler, Codespaces SDK download retries transient failures more aggressively, and CI preserves the bootstrap Gradle log as an artifact whenever a runner executes;
- `37d9c59e4d3c32dde943554e01f94f8a1abac047`: added `scripts/verify_bootstrap_apk.sh`; after a successful assemble it verifies the APK signature and the merged bootstrap manifest contract with `apksigner` and `apkanalyzer` before upload;
- `f2c8acbedfccb5807686925838a0492520c0ddca`: local build now checks both Java runtime 17 and `javac 17`, and CI explicitly preserves Gradle pipeline failure status through `pipefail`.

The post-build verifier checks the bootstrap application ID, version, min/target SDK, absence of permissions/services/providers, a single MainActivity, signature validity, and checksum.

No successful APK is claimed. The next real build still must reproduce or clear the last `:bootstrap:assembleDebug` failure.
