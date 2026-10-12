# CELL-05.1 — Exact Jarvis Kotlin compatibility verification

Date: 2026-10-12. Research-only. **NO Codex, Work, wallet/payments, Gradle, API requests, GitHub Actions or Android device used.**

## Pin and scope

- Android project reference: `fix/hearing-offline-voice-20261012` at **`f7651121b1893fc087b8db9558444113ca30362b`**.
- Isolated CELL research: `research/cell-experience-observer-20261012`; no modification under `app/`, `main`, or active Jarvis branches.
- The previous 17/17 CELL-05 tests were run with type-compatible local fixture copies; this run deliberately uses the **exact content from GitHub** for the original Java-free Kotlin contracts, verified by Git blob SHA.

Exact original Jarvis Git blobs used:

| Source | Git blob SHA |
|---|---|
| `Action.kt` | `6f61c352e61bfbd175dc8750dc243c546909ed2d` |
| `LocalActionEvidence.kt` | `855a5d04ed8ff2b032c05e55b0e012d03cb9abd1` |
| `VoiceTaskTrace.kt` | `c02be771ace32cf3676cd44d82bb8da72b2fa796` |
| `TaskEvidenceLedger.kt` | `6142f2da02d22c8a4d35463eb0582e227988c847` |

GitHub did not expose a full local clone through the connector. The four original file bodies were reconstructed in a clean local test directory from the GitHub connector and **all four local `git hash-object` digests matched** their original remote blob hashes before compilation. No test substitute was used for these four classes.

## Actually executed

- Kotlin CLI **1.9.0**, OpenJDK **21**.
- `bash cell-research/android-memory/test_host.sh` in a local directory with the exact Jarvis source files above:
  - Original CELL-05 `ExperienceJournalJvmTest`: **17/17 PASS**.
  - New `LedgerAcceptanceJvmTest`: **6/6 PASS**.
  - Kotlin compilation and JVM execution: **PASS**.
- No Android SDK or Gradle build available locally, no APK produced, no phone check.
- No model calls and no paid services.

## New negative and compatibility observations

1. Once `TaskEvidenceLedger.localResult()` accepts a flashlight confirmation, it transitions to `STATE_CONFIRMED` and its action counter increments exactly once. Repeating the receipt after terminal status is ignored.
2. Once `TaskEvidenceLedger.cancelled()` is recorded, **late** local or cloud action receipts do not change that cancelled task, and action counters stay at zero.
3. **Confirmed integration hazard:** calling the research-only `JarvisReceiptMapper.fromTypedResult()` directly on the same late typed result still produces a `STATE_CONFIRMED` candidate; it knows nothing about the existing ledger's cancellation decision. This is a positive test of an **unsafe path**, not a passed safety gate. Therefore **never hook the mapper directly to `ActionEngine` or use its output as evidence of accepted execution**.
4. For a cloud multi-step task, the ledger can count a verified individual Android receipt while the task itself remains `RUNNING`, and later becomes `RETURNED_UNVERIFIED` on model return. One verified step does not prove the entire task succeeded.
5. An unknown/missing task ID cannot add a ledger receipt.
6. `SecurityException` maps to `BLOCKED`; it must not be promoted to success.

The adapter's direct-result gap was already identified as a prospective integration risk in CELL-05; this run **reproduced it against the real current Jarvis ledger**.

## Actual changes

- Added `cell-research/android-memory/tests/LedgerAcceptanceJvmTest.kt`.
- Updated `cell-research/android-memory/test_host.sh` so future authorized checkouts compile and execute both suites against actual repository classes, including `TaskEvidenceLedger.kt`.
- Both changed blobs were compared to the **exact locally tested files** by Git SHA:
  - test: `5a1378604f2e9b2a8dc78580397e3dd0e5de6cc2`
  - host script: `3635f725060ad0f09d5ebbc811644fe15c79291e`

## Boundaries / next step

- CELL-05 research memory is **still not wired into Android**. The exposed `VerifiedActionEvent` constructor is not an attestation mechanism; AES-GCM authenticates persisted bytes against corruption/tampering but not genuine physical action execution or rollback of a valid older ciphertext.
- Before enabling it, design an **atomic post-ledger-acceptance event hook**, emitted only inside or immediately after the accepted ledger transition. Do not infer acceptance from a race-prone independent before/after poll.
- Keep a disabled-by-default Lab flag; supply the real AES-256 key from Android Keystore; use bounded async persistence off microphone/UI threads; enforce one writer and private storage; add rollback/migration tests.
- Do not alter `OwnerGate`, confirmations, cancellation, the hearing engine or Android safety rules.
- Android Gradle and actual Samsung A52 checks require an authorized build/device environment. **BLOCKED in this run**. Do not call the APK built or tested.
