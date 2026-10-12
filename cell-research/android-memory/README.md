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
