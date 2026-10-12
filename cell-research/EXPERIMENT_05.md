# CELL-05 — passive encrypted experience journal, isolated prototype

Date: 2026-10-12. **Prototype status: Kotlin/JVM compiled and locally unit-tested; not Android-integrated or device-verified.**

## Sources inspected

Current Jarvis `fix/hearing-offline-voice-20261012` HEAD `f7651121b1893fc087b8db9558444113ca30362b` read with GitHub: `AGENTS.md`, `DEVELOPMENT_RULES.md`, `PROJECT_STATE.json`, `CODEX_HANDOFF.md`, `Action.kt`, `TaskEvidenceLedger.kt`, `LocalActionEvidence.kt`, `CompletionVerifier.kt`, `VoiceTaskTrace.kt`, `AgentRuntime.kt`, `ConversationStore.kt`, and voice service entrypoints.

The existing `LocalActionEvidence.classify` verifies flashlight and volume returned states, classifying the rest conservatively. Task evidence is bounded to the current process and disappears on restart. `VoiceTaskTrace` IDs are process-local. `ConversationStore` contains user/assistant content and must not be repurposed as evidence memory. These facts informed an **additive-only** design.

## Implemented in the isolated research branch

- `android-memory/src/ExperienceJournal.kt`: typed, bounded, encrypted, optional journal; disabled by default; no dispatch or planner hooks.
- `android-memory/src/JarvisReceiptMapper.kt`: pure typed adapter using `Action` and `LocalActionEvidence`, recording only `SET_FLASHLIGHT` and `SET_VOLUME` without argument values.
- `android-memory/tests/ExperienceJournalJvmTest.kt`: standalone Kotlin host suite.
- `android-memory/test_host.sh`: repeatable host compile with the **real checked-out Jarvis** source files, no CI.
- `android-memory/README.md`: exact requirements for Android Keystore, post-ledger event acceptance, private storage, asynchronous persistence, and A/B device tests.

Research core uses AES-GCM via injected `SecretKey`; test secret exists only inside standalone JVM test code, not in an Android APK. A real application must create a Keystore key outside this module. The authenticated snapshot detects modification but not replay of a previously valid encrypted snapshot; no cryptographic provenance from physical device yet.

Default policy: 128 records, 30-day retention, max encrypted snapshot 64 KiB; hard pre-allocation rejection of files above 1 MiB; expired events purged on enabled read. Only enum outcomes, route, version and non-identifying event/session IDs are stored. `NONE` is never a persisted evidence state. `SafeExperienceObserver` isolates storage exceptions from the action caller. The pure mapper does not trigger any Android action.

## Tests actually executed

- Kotlin CLI 1.9.0, OpenJDK 21 in isolated host environment.
- `kotlinc ... -include-runtime -d ...` = PASS.
- **17/17 host regression cases PASS**, including restart persistence, encrypted bytes, forged/tampered ciphertext refusal, wrong key, idempotence, bounds, expiration + physical deletion, compaction, oversized file rejection, exception isolation, adapter classification, unsafe action exclusions, and no IO when disabled.
- For these local JVM tests, minimal *fixture copies* of `Action`, `LocalActionEvidence`, `VoiceTaskTrace` were used; compilation against the exact pinned repository files is provided via `test_host.sh` but **NOT YET EXECUTED** in an actual Git checkout.
- Full Android Gradle compilation: **NOT RUN**. APK: **NOT BUILT**. Physical A52: **NOT TESTED**.
- OpenAI API calls: **0**. GitHub Actions: **0**.

## Outstanding integration hazards

1. Do not observe a result after `TaskEvidenceLedger` rejected it as cancelled/stale. Need a post-acceptance hook rather than direct dispatch observation.
2. App-private Android Keystore key creation, rotation and backup/reinstall behavior need their own tests.
3. Writes must run off mic/main thread using a bounded queue; failures must not block action completion.
4. Multiple journal instances lack a global file lock. Integrate exactly one writer or implement coordination.
5. AES-GCM detects tampering with ciphertext but not replay of a previous valid snapshot. Stronger device attestation is **not claimed**.
6. No user UI switch, privacy deletion UI, no Android module integration, no device benchmark yet.

## Next step

Run `test_host.sh` against the exact fresh Jarvis HEAD in an authorized checkout and resolve any compiler mismatch. Then build an **isolated Lab-only** adapter with Keystore + async queue + disabled default setting, preserving working Jarvis app and requiring ledger-accepted results before journaling. Execute Gradle and A52 A/B test only when build environment is available; do not merge until separately approved.
