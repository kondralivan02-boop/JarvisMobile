# CELL-07.1 Android Storage Integration Gate

Standalone TEST APK: `io.jarvis.cell07.storagegate`. No permissions, network,
Jarvis dependency, OwnerGate bypass, command execution or root project inclusion.
Base CELL-07: a3e8e85b27a5c5173f2e04dd2ebc55639d5538af.

## Reuse and limits

`prepare_sources.py` reuses pinned CELL-05.9 AtomicPrivateFileJournal from a0f809a,
and mechanically extracts its exact provider-IV/AAD AES-GCM methods with a
separate CEL071-V1 header. No new independent cipher implementation. Existing
ExperienceJournal's fixed flashlight/volume schema cannot store CELL-07 records.
GateStore is a TEST-only record codec/provider using that storage/cipher, current
MemoryContextGenerationGuard and ControlledMemoryBridge. It is not a production
adapter or migration of existing history. Dates/expiry/authentication of human
confirmation are deliberately not claimed supported.

### Boundary regression update (2026-10-22)

Reviewed against remote CELL-07 HEAD `7ae7a8b5f5ca83520e73afe0dbf3d8d755cefc08`.
The existing manual recovery UI and all seven modes are retained. No Jarvis app,
OwnerGate, voice, action execution or original CELL-05.9 storage source changed.

- Provider/policy exceptions return `Unavailable` through the research read bridge;
  `CancellationException` still propagates, and OFF/epoch rechecks still apply.
- GateStore applies the result limit after selecting confirmed in-scope records.
  An earlier candidate cannot hide a later confirmed record.
- DELETE requires ON before touching storage or changing the generation. Explicit
  WIPE remains available at OFF. Invalid limits are rejected before decryption.

Verification on JDK 17 / Kotlin 2.2.10, Android SDK 37 / Gradle 9.6.0:

```bash
bash cell-research/cell-07-memory-contract/test-jvm.sh
# 15 scenarios PASS (11 existing + 4 error/cancellation scenarios)
bash cell-research/cell-07-android-storage-gate/test-host.sh
# 11 scenarios PASS (8 existing + 3 query/OFF regressions)
bash cell-research/cell-07-android-storage-gate/tests/test_process_recovery_host.sh
# 11 scenarios PASS: 7 SIGKILL modes with repeated fresh-JVM verification,
# and 4 rejection/timeout scenarios
gradle -p cell-research/cell-07-android-storage-gate \
  compileDebugKotlin compileDebugAndroidTestKotlin lintDebug \
  --console=plain --no-daemon -Pkotlin.compiler.execution.strategy=in-process
# BUILD SUCCESSFUL; lint 0 errors, 7 warnings
git diff --check
```

Before the fix, the new bridge regression failed with an uncaught IOException;
the storage regression returned Empty instead of the later confirmed record.
The Gradle command compiles the standalone gate and instrumentation source; it
does not assemble/install an APK or execute instrumentation. AndroidKeyStore,
Samsung runtime and real Android process-death verification were NOT RUN: no
ADB device was connected. Host crypto/SIGKILL results are not Android evidence.

Single synchronized owner serializes mutations/read/deletion. Default and reopen
are OFF. OFF retains ciphertext; DELETE/WIPE finish OFF; deletion failure leaves
DELETING. No async queued write API is exposed. Exact-version confirmation/replay
checks apply to synthetic records only, not real consent. Keystore initialization
is lazy; missing key with existing history refuses regeneration. WIPE removes
main/tmp; does not remove a retained key. Test suite explicitly removes only its
own random aliases at cleanup. Old APK/artifacts are untouched.

## Commands

- `bash cell-research/cell-07-memory-contract/test-jvm.sh`: 11 boundary scenarios.
- `bash cell-research/cell-07-android-storage-gate/test-host.sh`: 8 host storage
  scenarios, real temp files and host AES; NOT AndroidKeyStore.
- `gradle -p cell-research/cell-07-android-storage-gate assembleDebug assembleDebugAndroidTest lintDebug`.
- With a connected authorized Android runtime only:
  `adb shell am instrument -w io.jarvis.cell07.storagegate.test/io.jarvis.cell07.storagegate.StorageInstrumentation`.
  UI "Запустить тест" runs same 8 Android cases off main; SAF saves redacted report.

Android cases: default OFF/no key/file; persisted candidate/exact version/replay;
ON-OFF-ON stale epoch; same-process reopen defaults OFF/persisted confirmation;
DELETE target only; tampered ciphertext unavailable/preserved; missing key/no
regeneration; WIPE main/tmp/fresh initialization. JVM's existing 11 scenarios
also exercise in-flight/policy-time invalidation. No secrets/content in report.

## Not proved

Same-process reopen is NOT process death. CELL-06.5 interrupted-write/process
recovery gate remains unchanged and reusable, but its event schema is not this
record schema. CELL-07.2 adds process-death confirmation/version recovery and interrupted-write
scenarios below; Android execution remains required. Concurrent publication needs
further testing.
Atomic move is not fsync/power-loss durability. This in-memory epoch is not
persisted. History never grants Android permissions; consumer final-publication
recheck and trusted confirmation adapter remain future integration requirements.
No instrumentation PASS without device execution.

## CELL-07.2 Process Death / Recovery

Extends this existing APK (versionCode 2); no new application. Uses the SAME
GateStore and pinned AtomicPrivateFileJournal. Only its generated TEST copy gains
the existing CELL-06.5 InterruptedWriteProbe hook after tmp flush/before rename.
The original CELL storage source and production source sets remain unchanged.

Protocol has separate `prepare`, process termination, `verify`, `cleanup` phases.
A checkpoint stores synthetic mode/process metadata only. Same-process verify is
rejected. A fresh instance defaults OFF without touching a key. Explicit ON is
used only for the isolated read assertions; no old ON setting is auto-restored.
Each mode has its own test directory/Keystore alias; prepare refuses to overwrite
an existing checkpoint. Successful cleanup removes only that mode's test files
and key. Failed checks keep evidence; inspect or explicitly cleanup before retry.
No report includes plaintext memory, ciphertext, key material or user secrets.

Modes:
- READ: committed version 2 confirmed record survives; persisted version 7
  candidate still requires exact version confirmation; replay rejected.
- OFF: OFF before death; fresh process is OFF; explicit ON reads retained history.
- DELETE: deleted ID absent, other record survives, confirmation cannot resurrect it.
- WIPE: main and tmp absent, fresh process sees no records; key creation not needed.
- INTERRUPTED: actual writer paused after encrypted tmp flush, before atomic rename;
  kill process, retain committed baseline, never promote unacknowledged tmp record.
- TAMPERED / MISSING_KEY: Unavailable, failed writes preserve bytes; no replacement key.
Repeated verify runs in another fresh process check stability/no duplicates.

Host: `bash cell-research/cell-07-android-storage-gate/tests/test_process_recovery_host.sh`
compiles once, runs 7 modes with child SIGKILL + two fresh JVM verifications each,
and 3 negative cases (same process, checkpoint collision, absent checkpoint).
Uses synthetic host AES key: this is NOT AndroidKeyStore or Android runtime PASS.

Android: build app/test APK, connect one authorized device, then run
`bash cell-research/cell-07-android-storage-gate/test-android-recovery.sh`.
The script installs ONLY this gate/test APK with `-r`, runs the registered
StorageInstrumentation with mode/phase arguments, force-stops ONLY this gate,
then starts separate verify instrumentation (twice) and explicit cleanup.
Zero/multiple authorized devices -> BLOCKED before installation. No Jarvis install,
force-stop, permissions or OwnerGate operations. Version 0.2 UI was only 07.1 same-process testing. Version 0.3 adds the manual
recovery UI described below; instrumentation remains supported.

A checkpoint can be explicitly cleared with the same runner's `phase=cleanup`,
`mode=<mode>`. Do not clear failed evidence blindly. Process termination is not
power-loss; no fsync/durable power-loss guarantee. The interruption tests one exact
window, not every partial-write/rename/ack race. Multi-process concurrent writers,
trusted human confirmation, epoch persistence/migrations/expiry remain outside gate.

## CELL-07.2 manual gate (no ADB)

Version 0.3 / versionCode 3, SAME applicationId and debug certificate.
Russian UI selects READ/OFF/DELETE/WIPE/INTERRUPTED/TAMPERED/MISSING_KEY and offers
prepare, verify recovery, explicit cleanup and SAF report export. No additional
permissions, applications or computer required for manual runtime testing.

1. Select mode, prepare, wait for saved-checkpoint instruction.
2. Android Settings → Apps → CELL-07.2 Storage Gate → Force stop (NOT clear data).
3. Open the app again, select the SAME mode, verify recovery, export report.
4. Export before cleanup. Cleanup preserves reports, erases only synthetic mode
   checkpoint/key. Repeat for other modes. Existing checkpoints are not overwritten.

Prepare/cleanup/same-process verification are NOT RUN, never recovery PASS.
Successful verification requires changed processToken and all core assertions.
Saved PASS refers only to its timestamp/run. Report and selected mode survive
Activity recreation and force-stop; rotation/backgrounding never satisfies death.
Reports contain bounded timestamps/stages/status/error class/API/build/scenario,
not contents, ciphertext, key, transcript, device fingerprint or account identity.
Seven bounded per-mode reports survive checkpoint cleanup; SAF exports frozen text.
Report errors retain current UI text when persistence/export fails.

One process-owned bounded worker, Activity-independent execution, lifecycle polling
only while visible, bounded export worker, no main-thread key/IO/latch waits.
INTERRUPTED waits up to 8 seconds for the actual pause off UI. A 3-minute watchdog
aborts/releases the paused writer if the user does not stop the app; checkpoint
and committed baseline remain, expiry is recorded, verification cannot PASS.
Kill the app within 3 minutes for this mode. Timeout does not auto-erase evidence.
Host regression adds timeout/resource-release coverage to previous 10 cases.

Manual force-stop covers process death, NOT battery/power loss or every crash window.
Phone runtime and UI correctness remain unverified until actual user testing.
