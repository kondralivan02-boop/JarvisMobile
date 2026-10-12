# CELL-05 — Android-compatible passive encrypted experience journal (RESEARCH ONLY)

Research branch **`research/cell-experience-observer-20261012`** is based on JarvisMobile `fix/hearing-offline-voice-20261012` SHA `f7651121b1893fc087b8db9558444113ca30362b`. Nothing in this folder is included in `app/src/` or `app/build.gradle.kts`. **No APK contains this implementation yet.**

## Model

- `VerifiedActionEvent` is a fixed-schema historical event: randomly generated event/session UUID, process-local positive task ID (never globally trusted), time, `LOCAL|CLOUD`, `SET_FLASHLIGHT|SET_VOLUME`, the exact current `LocalActionEvidence` category, and 40-hex build SHA or `unknown`.
- It **never contains** action arguments, transcript, prompt, model output, Android result strings, contact information, notification content, camera output or credentials.
- `JarvisReceiptMapper.fromTypedResult()` is a pure **sample adapter** using original typed `Action` and `LocalActionEvidence`. It does not call `ActionEngine`. It rejects every other action type, including `Home`/`OpenApp`.
- `ExperienceJournal` is disabled by default; off means **zero read/write** on routine calls.
- When deliberately enabled, it stores only AES-GCM authenticated ciphertext, bounded at 128 records / 64 KiB / 30 days by default. Records are filtered on read; expired entries are physically compacted/erased. One event UUID is appended at most once.
- Key is **injected** as `SecretKey`. Unit tests use a 32-byte fixture. On Android it **must** come from a separately implemented Android Keystore AES-256 key generator (no key is hard-coded in shipping source or file). The codec authenticates entire stored snapshot, but **does not prevent replay/rollback of old valid encrypted snapshots** or attest that the Android hardware action occurred. Confirmation must come from fresh `LocalActionEvidence` after execution.
- Journal writes are atomic rename within one directory and failure throws; `SafeExperienceObserver` catches ordinary exceptions without affecting caller. `eraseByUserRequest()` only deletes the dedicated journal file.

## Explicit non-goals / blockers

**Not yet implemented:** Android application wiring, Lab-only UI preference toggle, Android Keystore provisioning/rotation, bounded off-main-thread queue, storage lock across multiple writers, authenticated action receipt sequence and rollback protection, Android Gradle compile, installation on A52, actual end-to-end persistence on device. Do not claim these from host tests.

The sample mapper would be unsafe if invoked on an action result that the current `TaskEvidenceLedger` has already rejected as stale/cancelled. **Before integration, add a post-ledger-acceptance notification contract; do not directly hook `ActionEngine` or change cancellation/confirmation semantics.** The memory must never authorize an action. Do not read historical records into the agent planner in this phase.

Use **only** `Context.filesDir` under an app-private namespace; no external or shared storage. Do not invoke synchronous filesystem writes on the voice capture/main thread. On disk IO/corruption/key loss, keep current Jarvis action result unchanged and log only a safe error code. Do not automatically reset a corrupt file; preserve for explicit user-approved erase.

## Host tests

After checkout of the branch, with Kotlin CLI and Java:

```bash
bash cell-research/android-memory/test_host.sh
```

The script deliberately compiles against **actual Jarvis** `Action.kt`, `LocalActionEvidence.kt`, `VoiceTaskTrace.kt`, rather than a stub. It does not invoke Gradle, OpenAI, Android permissions or GitHub Actions.

Initial local verification before GitHub upload used minimal interface-compatible fixture copies of those three Jarvis types because the private repository is accessed through a connector instead of a checkout in that runtime. Therefore the local compilation proves the research journal and sample adapter mechanics against those fixtures, **not yet their integration compilation against the exact repository files**.

## Planned device A/B, only after Lab-only integration and full build

A: memory switch off, Jarvis behavior unchanged. B: switch on, collect only finalized typed flashlight/volume outcomes from accepted tasks. Stop/restart app and inspect event IDs and evidence; nothing is re-executed from memory. Check RAM, file growth, battery impact, no new cloud requests, Accessibility re-enabled as required by Jarvis rules. Rollback by turning switch off; never change OwnerGate, confirmation tickets, wake handling or Android executor.

## CELL-05.2: post-ledger accepted receipt, bounded async writer, Android Keystore candidate

See [../EXPERIMENT_05_2.md](../EXPERIMENT_05_2.md) for executed test results and limitations.

Research-only new files:
- `src/AcceptedReceiptBridge.kt`: intended **replacement** for the existing call to `TaskEvidenceLedger.localResult()` or `recordActionResult()`, never a duplicate call. Uses the real singleton ledger's Java monitor to serialize read-before, one ledger write, read-after, then conditionally creates a historical event **only if the ledger accepted one typed action receipt**. Invalid route, cancelled, terminal, missing ID or unsupported action never emits experience. When routes mismatch, native ledger accounting is preserved but no experience is emitted. No Android action dispatch or permissions.
- `src/BoundedExperienceWriter.kt`: single daemon worker with fixed 1..256 pending-task queue, nonblocking `offer`, error isolation, counters, feature-off by default, best-effort shutdown. Queue-full and sudden process death can lose events. No exactly-once delivery guarantee.
- `android/LabExperienceFactory.kt`: **not part of any Android source set**. Lab-only Android Keystore AES-256-GCM bootstrap candidate, private app `filesDir` storage, private preference `cell_history_enabled` default OFF, fails closed for the memory feature. This Android-specific file has **not** been built with a real Android SDK.
- `tests/AcceptedBridgeJvmTest.kt`: host boundary tests including 80 concurrent cancel-vs-accept races, cloud/local cases, disabled mode, queue saturation, failures and feature toggle.

Run host checks from a checkout that includes the current pinned Jarvis `Action.kt`, `TaskEvidenceLedger.kt`, `LocalActionEvidence.kt` and `VoiceTaskTrace.kt`:

```bash
bash cell-research/android-memory/test_host.sh
```

**Integration constraints:** not wired to Android runtime, voice service, OwnerGate, safety policies, or UI. To integrate safely in the future, change one task-ledger call site to invoke the bridge **instead of** the old call (never both), enqueue its returned candidate outside the ledger monitor, and verify cancellation semantics at the real call site. The bridge's monitor serializes existing synchronized ledger methods in one process; it does not create persistent Android operation IDs or undo past actions. A stored experience remains an untrusted historical hint, never authorization or current-state proof. The Android factory's default-off preference does not expose any UI enabling path.

**Evidence boundary:** direct instantiation of `VerifiedActionEvent` or direct access to `ExperienceJournal` can still forge events if a caller has application privileges; the bridge and AES-GCM do not authenticate physical Android action receipts against a compromised app runtime or ciphertext rollback. Tests with stub Android APIs are syntax checks only, not Android Keystore integration proof.

## CELL-05.3: dry-run Lab receipt call-site facade (2026-10-12)

`src/LabEvidenceReceiptPort.kt` is a **research-only, not-yet-wired**
replacement for exactly one call to `TaskEvidenceLedger.localResult` or
`TaskEvidenceLedger.recordActionResult`. In disabled mode it forwards to the
native ledger with zero memory events. When enabled, it delegates through
`AcceptedReceiptBridge` and publishes only newly accepted typed receipts.
The sink must be nonblocking; the authorized Android candidate factory supplies
`BoundedExperienceWriter.offer`, which cannot wait for disk or encryption.
Do **not** install this port next to an existing ledger call, because doing so
would distort counting. A future migration needs integration tests for the
actual voice/cloud call sites before Android packaging.

`android/LabExperienceRuntime.kt` constructs a Lab-only session with a
fail-off result when the flag is absent, the package isn't
`io.jarvis.mobile.lab`, preferences fail, or KeyStore is unavailable. It
intentionally refuses to start persistence in a non-Lab package. The disabled
path makes **no** KeyStore or journal file access. Keystore initialization can
block: construct the session once off the UI/microphone threads, and close
once at lifecycle shutdown. Turning ON after an initially OFF creation requires
reopening the session, not a hidden background activation.

### Repeatable manual tests

`bash cell-research/android-memory/test_host.sh` -> 52/52 total host tests
(17 journal + 6 real-ledger + 16 bridge/writer + 13 receipt port).

`bash cell-research/android-memory/test_android_stub.sh` -> 4/4 tests for
Android Lab package/flag/failure branches with **synthetic Android API stubs**.
The latter does **not** prove real Android compilation or hardware Keystore
behavior. An Android SDK/Gradle build and on-phone tests are still required.

Code and results: `cell-research/EXPERIMENT_05_3.md`.
