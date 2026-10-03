# First APK stabilization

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

## Freeze rule

Until the first APK is installed and launched, do not add new product features
to this branch.
