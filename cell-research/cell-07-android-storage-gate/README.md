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
record schema. Android process-death confirmation/version recovery, interrupted
CELL-07 mutations and concurrent publication require future runtime tests.
Atomic move is not fsync/power-loss durability. This in-memory epoch is not
persisted. History never grants Android permissions; consumer final-publication
recheck and trusted confirmation adapter remain future integration requirements.
No instrumentation PASS without device execution.
