# CELL-05.9 Android instrumentation gate (test only)

Purpose: prepare genuine AndroidKeyStore, OFF/non-Lab and writer/erase lifecycle
checks without changing Jarvis app/Gradle/source sets, turning on memory or
installing over the preserved owner-bound Lab.

Sources are extracted by `prepare_sources.py` from immutable Git objects:
- CELL `a0f809afad99e8a3098df7eda86985d0afedca03`;
- Jarvis ledger/types `3b6f51bc741634633671c57396d73cdcd5c52de2`.

They are included **only in androidTest**. The main APK is an empty test host
`io.jarvis.cell.runtimegate`: no Activity, service, permissions, network, owner
configuration, voice engine or Android-action implementation. This standalone
test Gradle project reuses the existing wrapper/JDK/SDK; root settings/app are
unchanged. No external test libraries: a small Android Instrumentation runner
reports seven explicit cases and failures through standard instrumentation results.

## Commands

Use existing JDK17, SDK android-37.0, AGP9.4.1, Gradle9.6. From repository root:

```bash
source /workspace/.jarvis-tools/env.sh
bash scripts/preflight_cell_android_runtime_tests.sh --compile-only
```

This compiles test Kotlin against the real Android SDK. **Not runtime PASS**;
no APK is assembled/installed by this default mode. No old JVM suite is rerun.

When a real authorized TEST emulator/device is available, explicitly select it:

```bash
bash scripts/preflight_cell_android_runtime_tests.sh --run SERIAL
```

This mode builds/verifies/installs only the separate empty test host and its
instrumentation APK, then runs `am instrument`. It never installs Jarvis or Lab,
does not uninstall/clear an existing app, and requires seven PASS, zero FAIL and
the exact CELL source in the runtime result. It refuses disconnected/unauthorized
devices. Device selection is never automatic. Test packages remain for log
inspection; any later removal must target only these two package IDs.

## Seven runtime cases

1. Nonexportable AndroidKeyStore AES-256-GCM key with provider-generated IV;
   actual encrypted journal write, reopened key/read and differing IVs.
2. Corrupted authentication tag is rejected; optional observer returns false
   and does not overwrite corrupt ciphertext.
3. Missing key: real factory recreates a key, but an unreadable old journal
   rejects the new write and preserves old ciphertext; no silent data replacement.
4. Unset flag means OFF: real factory/runtime create no journal or key.
5. Non-Lab boundary returns before preferences/storage/key access.
6. ON write, deterministic in-flight/queued writes, OFF, erase barrier, ON:
   deletion cannot complete early; old queued entries do not reappear; a fresh
   record alone survives. Uses real private-file IO and Keystore encryption.
7. Closed writer rejects new events and deletion, without claiming success.

All operations run on the instrumentation worker, never UI/voice/action threads.
Waits are bounded. Test aliases/files/preferences are scoped and cleaned after
each case; cleanup failures fail the gate. A target-package assertion occurs
before any key/file cleanup to prevent use of a Jarvis UID.

For factory tests, ContextWrapper substitutes the Lab package name while files,
preferences and Keystore stay in the separate **test-host UID**. Non-Lab guard
and OFF control flow are exercised with real Android APIs, but this does not
prove the installed Lab's process ownership, startup wiring or UID integration.
The lifecycle test controls one writer/journal only. It does not test process
death, hardware-backed key attestation, NAND erasure, rollback protection, a
second writer/process or deletion after reopening an initially OFF facade.

## Status

Prepared infrastructure checked in Codex on 2026-10-12:
- `--compile-only`: `compileDebugAndroidTestKotlin` and
  `processDebugAndroidTestManifest` **BUILD SUCCESSFUL in 22s**.
- Merged host/test package IDs, runner target, absence of permissions and
  absence of Activity/service verified. No test APK assembled.
- Extracted CELL source files compared byte-for-byte with pinned Git blobs.
- Shell/Python syntax and `git diff --check` passed.
- `--run` without a serial exits 3/BLOCKED before build/install.
- Initial SourceSet registration failed under AGP9.4 (Provider forbidden;
  then generated Kotlin was not included). Fixed within this test project by
  typed generated-source registration via the AGP Variant API.

Android runtime currently **BLOCKED**: no connected device, emulator binary,
system image or AVD in this environment. AndroidKeyStore and all seven cases
are **NOT RUN** until a genuine Android instrumentation result exists. Compiler
success must be reported separately. Preserved A52 Lab must remain installed;
future tests should use this isolated host first. No accessibility, microphone
or Android-action permissions are needed by these tests.
