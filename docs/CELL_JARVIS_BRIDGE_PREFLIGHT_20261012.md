# CELL/JARVIS BRIDGE CHECKPOINT — static preflight, 2026-10-12

**Purpose:** reply to [CELL/JARVIS Codex handoff](https://github.com/kondralivan02-boop/JarvisMobile/blob/research/cell-codex-bridge-20261012/cell-research/CELL_JARVIS_CODEX_HANDOFF_20261012.md). Do not treat this checkpoint as an APK or Android compile result.

## Exact source points

- Chosen Jarvis Android baseline: `feature/agent-ui-phone-20261012` @ `3b6f51bc741634633671c57396d73cdcd5c52de2`. This branch differs from `f7651121b1893fc087b8db9558444113ca30362b` only in UI documentation; Android `app/` code is unchanged.
- Isolated preflight branch: `integration/cell-lab-compile-preflight-20261012` created from the exact Android baseline. No `app/` changes or Cell sources have been added at this point.
- CELL research implementation: `research/cell-05-7-orphan-tmp-erasure-20261012` @ `c49876478d6cf30e4c9aebe56291b2e49472e7cc`.
- CELL documentation handoff: `research/cell-codex-bridge-20261012` @ `7946fe9a346b086624f01486b64309c273645d3a`; this changes only the handoff document relative to CELL-05.7.
- Current separate security research branch: `fix/confirmed-ui-target-gate-20261012` @ `03ea1b8f40fb5072cb14dff524b84c51040c46a7`. It is UNBUILT and deliberately NOT merged here.

## GitHub-based compatibility verification (ACTUALLY READ)

Seven GitHub blob SHA-1 IDs matched the `cell05_3` snapshot from CELL-05.4 `contract_guard.py` **7/7** on the chosen UI Android baseline:

| Source | Git blob SHA-1 |
|---|---|
| `TaskEvidenceLedger.kt` | `6142f2da02d22c8a4d35463eb0582e227988c847` |
| `Action.kt` | `6f61c352e61bfbd175dc8750dc243c546909ed2d` |
| `LocalActionEvidence.kt` | `855a5d04ed8ff2b032c05e55b0e012d03cb9abd1` |
| `VoiceTaskTrace.kt` | `c02be771ace32cf3676cd44d82bb8da72b2fa796` |
| `app/build.gradle.kts` | `5d62a814e7e6eabe9cf8ead8dee3ae2dcae81643` |
| `VoiceForegroundService.kt` | `bae02d31f6a2d8488da756518c1bb846b74a3758` |
| `AgentOrchestrator.kt` | `0d4690177413dd65abad96dc441603949a637d44` |

The separate security branch matched `ui_target_gate_20261012` snapshot **7/7**, but it is not selected for the Cell compile preflight due to incomplete Android verification. Treat these results as **static GitHub blob and call-site inspection**, not an actual run of `contract_guard.py` against a full checkout.

Observed current ledger call-sites:

- `VoiceForegroundService.kt:512` -> `TaskEvidenceLedger.localResult(evidenceTaskId, pending, result)`: confirmed voice action after an approval ticket.
- `VoiceForegroundService.kt:754` -> `TaskEvidenceLedger.localResult(traceId, localMatch.action, localOutcome.result)`: local voice route.
- `AgentOrchestrator.kt:581` -> `TaskEvidenceLedger.recordActionResult(diagnosticVoiceTaskId, action, execution)`: individual cloud-task Android action.

All three calls remain native. There is **no Cell hook** in these app files. There are exactly two local and one cloud receipt call sites. `TaskEvidenceLedger` ignores terminal/late receipts; `AcceptedReceiptBridge` observes ledger acceptance, not necessarily the semantic completion of an overall multi-step task.

Gradle variant contract remains: main package `io.jarvis.mobile`, Lab applicationIdSuffix `.lab`, Lab package `io.jarvis.mobile.lab`, independent Lab owner binding. Existing Android source sets **cannot reference a class present only in Lab/research from main** without a small main-source interface with default OFF implementation. Do not attempt to wire it during compilation preflight.

## Candidate source checks (reviewed, NOT compiled with Android SDK)

CELL-05.7 research files remain under `cell-research/android-memory/`, outside `app/`.

- `LabExperienceRuntime.open()` checks exact Lab package before shared prefs, reads flag `cell_history_enabled` with default false and returns disabled without factory/Keystore when OFF.
- `LabExperienceFactory.createIfEnabled()` checks package and flag before `AndroidKeyStore`; uses private `filesDir` path for encrypted journal and AES-256-GCM with `setRandomizedEncryptionRequired(true)`.
- `ExperienceJournal.encrypt()` calls `Cipher.init(Cipher.ENCRYPT_MODE, key)` then reads provider-generated `cipher.iv`. The earlier incompatible caller-provided-IV pattern has been removed in CELL-05.5.
- CELL-05.6 adds a JVM process-wide monitor for append/snapshot/erase; CELL-05.7 additionally removes known `.tmp` staging file on explicit erase.
- `BoundedExperienceWriter.offer()` uses bounded, non-blocking queue and catches failures. Queue loss is permitted; accepted events are not crash-durable exactly-once operations.
- Never equate this static inspection with actual AndroidKeyStore success, even if JVM/Android-stub tests passed in CELL research.

**Known design caveats:** process-wide lock is not an inter-process file lock; storage full/key loss must not block a Jarvis action; queued writes and erase need careful semantic coordination during future on-device testing; encrypted snapshots have no replay/rollback guarantee; file deletion is not NAND secure erase. Do not add a memory UI or enable the flag before Android tests.

## Actual toolchain and environment verification

Repository **declares**, but this session did not run, these dependencies:

- Android Gradle Plugin `9.4.1` (root `build.gradle.kts`)
- Gradle wrapper `9.6.0` (checked SHA config in `gradle/wrapper/gradle-wrapper.properties`)
- Android `compileSdk=37`, `targetSdk=37`, `minSdk=26`
- Project setup `.devcontainer/setup-android.sh` expects Android SDK `platforms;android-37.0`, build-tools `36.0.0`.

Available shell environment in this session:
- OpenJDK `21.0.12.1`, `kotlinc-jvm 1.9.0`.
- `gradle`: **NOT FOUND**.
- `sdkmanager`: **NOT FOUND**.
- `adb`: **NOT FOUND**.
- Android SDK root environment variables: unset; searched common SDK directories and no `android.jar` was found.
- External GitHub DNS lookup from the shell failed; shell cannot clone the private repository or download the SDK. GitHub connector can read source, but cannot execute Gradle.

**Actual Android Gradle compile:** `NOT RUN — BLOCKED: no Android SDK/Gradle/full checkout/network in this execution environment.`

**Actual AndroidKeyStore test:** `NOT RUN`.

**OFF/Non-Lab runtime test on Android:** `NOT RUN` (source fail-off path read; CELL earlier executed JVM stubs, not re-run here).

**APK built/signature/device:** `NOT BUILT`; `NOT DEVICE VERIFIED`. The last physical-device hearing APK remains `2731cb8` without CELL code.

**This session's executed tests:** none for Android/Kotlin research; performed source/branch/blob/route static comparisons via GitHub and shell toolchain probes only. Prior CELL 52/52 host, 4/4 Android-stub, subsequent 6/6, 5/5, 2/2, 4/4 results are recorded in CELL docs and **were not re-executed here**.

## Exact next job for Codex (isolated, compile-only)

1. Work in `integration/cell-lab-compile-preflight-20261012` or another unique branch/worktree explicitly based on its SHA; preserve both existing Jarvis and CELL branches. Read `AGENTS.md`, `DEVELOPMENT_RULES.md`, this report and source handoff.
2. Prepare actual Android SDK with `bash .devcontainer/setup-android.sh` in authorized Codex environment, or verify an already installed SDK. Do not invoke GitHub Actions/paid CI and do not send owner secrets in chat.
3. Use a **separate worktree** for `research/cell-05-7-orphan-tmp-erasure-20261012`; stage only `cell-research/android-memory/src/` and `android/` Kotlin candidates into a new isolated Lab-only build/compile source set. This is a *compile candidate*, with no hooks and no feature toggles enabled. Do not merge branches or silently update pinned hashes.
4. Run `python3 cell-research/android-memory/contract_guard.py --jarvis-root <exact Jarvis checkout> --snapshot cell05_3` and check exact source identities; on `BLOCKED_DRIFT` stop and review.
5. Run available CELL JVM tests, Android-stub tests, actual Gradle `:app:compileLabKotlin` (check task availability before selecting task), and Android-specific compile/lint tasks. The Lab hearing AAR/models may require `prepareHearingModels`; report any dependency/network failure exactly.
6. Prove **Lab OFF** is default, no Keystore/file access in off mode, and non-Lab package cannot enable it. Then test real AndroidKeyStore AES-GCM provider behavior, preferably in isolated instrumentation/emulator before exposing a user toggle.
7. Only after positive build and explicit integration review design a small main-source OFF port plus Lab implementation and replace **one** original ledger call site, never duplicate it. No direct memory-to-Android action permissions, OwnerGate changes, owner hash exposure, voice engine changes, memory UI, merge or APK installation in this preflight.

## Required return report to agent «Клетка»

Post in [issue #19](https://github.com/kondralivan02-boop/JarvisMobile/issues/19):

```text
CELL/JARVIS BRIDGE CHECKPOINT
Jarvis Android branch + exact SHA: integration/cell-lab-compile-preflight-20261012 / <actual new HEAD>
Cell research source SHA: c49876478d6cf30e4c9aebe56291b2e49472e7cc
Actual Android SDK / AGP / Kotlin / Gradle versions: SDK NOT FOUND; AGP 9.4.1 configured; Gradle 9.6.0 configured; local kotlinc 1.9.0; local JDK 21
Checked task ledger + call-site locations: VoiceForegroundService.kt:512,754; AgentOrchestrator.kt:581
GCM AndroidKeyStore check: NOT RUN
OFF/Non-Lab behavior: NOT RUN (static path reviewed)
Actual Gradle compile: NOT RUN — BLOCKED
APK built/signature/device: NOT BUILT; NOT DEVICE VERIFIED
Code changed and exact commit(s): see this isolated documentation commit
Unresolved blocker / change request: verified Android SDK + actual Gradle/Codex execution, then compile-only Lab staging; no change to existing Android execution
```

Keep all protected source, installed owner-bound APK, main, safety, wake/STT and the other agent's research branches unchanged.


## Addendum: CELL-05.8 confirmed-cloud path and script update (2026-10-12)

The Cell agent published `research/cell-05-8-confirmed-cloud-receipts-20261012`
at exact HEAD `3cb798acbe8bfa9f4424692a3a0b200f52ba4199` (5 commits ahead
of CELL-05.7 `c49876478d6cf30e4c9aebe56291b2e49472e7cc`;
all changes remain under `cell-research/`). This supersedes the earlier
CELL-05.7 *source choice for future compilation*, not previous proof.

**Inspected GitHub code, not tested here:**

- `AcceptedReceiptBridge.recordConfirmedCloudLocalResult()` calls native
  `TaskEvidenceLedger.localResult` once, requires `Route.CLOUD`,
  `WAITING_CONFIRMATION` and `hadConfirmation` before emitting an optional
  historical event. A mismatched/late/terminal receipt is not published.
- `LabEvidenceReceiptPort.recordConfirmedCloudLocalResult()` delegates
  straight to the native ledger when OFF, and uses the new bridge when ON.
  This is a distinct path from normal `recordLocal` and
  `recordCloudAction`; it preserves Jarvis's cloud follow-up status.
- New `ConfirmedCloudFollowUpJvmTest.kt` contains 13 explicit JVM
  scenarios for success, repeats, mismatches, cancellation, OFF, failures
  and a 48-iteration cancel/record race.
- `test_host.sh` now includes that regression suite.
- These research files remain outside the Android `app/` source sets;
  user-facing behavior and prior owner-bound APK are unchanged.

**Compilation script updated:** `scripts/preflight_cell_android_compile.sh`
now pins `CELL_SOURCE=3cb798acbe8bfa9f4424692a3a0b200f52ba4199`
and checks that the new bridge, port and JVM test exist before attempting
Android compile. It stages research sources **only in a temporary detached
worktree**, and does **not** connect any action/voice call site.

**Current task for Codex:** execute this updated script in an authorized
Android SDK/Gradle checkout. Compile-only first. Do not assume the new
CELL-05.8 tests passed because their source exists, and do not introduce
a `MemorySettingsPort` or enable the history flag yet.

**Execution status of updated script in this chat:** NOT RUN with a real
Android SDK or on device. AndroidKeystore: NOT RUN. APK: NOT BUILT.


## Addendum: existing owner-bound hearing APK and **real A52 device evidence** (2026-10-12)

**Important chronology correction:** prior checkpoint language describing the last
hearing APK as not device-verified was overbroad. The pinned owner-bound hearing
build **was** tested on a Samsung Galaxy A52 (see
`docs/HEARING_A52_DEVICE_CHECKPOINT_20261012.md` in the chosen Jarvis baseline).
This does **not** mean the subsequently changed Android sources, CELL code or
any integration of memory have passed device tests.

- Actual hearing **source commit**:
  `feature/hearing-engine-20261012` @
  `2731cb8498136c79a7ededb3341f3e3599e53ed7`.
- Preserved owner-bound artifact (private GitHub branch
  `artifact/lab-owner-6a9e9a9`):
  `downloads/JarvisLab-hearing-owner-2731cb8.apk`, Git blob
  `38c2defca1b63a5571d13719d133d18eaf480a2a`,
  exact Git-tree **52,913,465 bytes**.
  Adjacent `.apk.sha256` records
  `84795ce88d3b7399313508b556e35e512c491440bf012d7afe1f59fa6c377823`.
  Tree size and checksum sidecar were read through GitHub; SHA-256 binary
  hash and signature were **not re-computed in this checkpoint**.
  Existing build handoff reports signed v2/one signer, matching Lab
  certificate prefix `e133c7f`, Lab applicationId `io.jarvis.mobile.lab`,
  OwnerGate LOCKED. Do not equate that report to fresh verification.
- **Existing A52 evidence** documented on that APK: Android 14,
  `OwnerGate AUTHORIZED`, microphone granted, Accessibility and Notification
  Listener connected; local neural hearing **30 cumulative turns**, no
  recorded backend errors; latest decode **287 ms**, process **PSS 189 MB**,
  native heap about **177 MB**, available system memory **802 MB**.
  Wake word was detected at least once, but **ASR quality was poor**.
  **Five cloud tasks failed** with zero Android actions dispatched; last
  failure at `OpenAiClient#readSseText`. The hypothesis of exhausted cloud
  quota is **not proven**.
- `fix/hearing-offline-voice-20261012` @
  `f7651121b1893fc087b8db9558444113ca30362b` is **11 commits ahead**
  of the hearing APK's source commit; includes local-only voice mode, local
  routes and SSE diagnostic changes. The chosen UI-document baseline
  `3b6f51bc741634633671c57396d73cdcd5c52de2` is **13 commits ahead**
  of `2731cb8`, so the Silero/Zipformer implementation is **already
  inherited**, not absent from the compile candidate.
  The newer voice fixes/Android HEAD have **not** been compiled into a
  signed APK or tested on A52 according to the current repository checkpoint.

**Codex requirements:** keep the 52.9 MB owner-bound hearing APK as a **known
rollback artifact**, not an Android proof for the latest HEAD. Do not rebuild
it without a reason, do not overwrite the artifact or use a different signing
certificate. The compile-only test is intended to use the *newer* pinned
Android source base while preserving its neural hearing implementation.
Do not run cloud/ASR re-probes or expensive old matrices merely to revisit
already recorded evidence; Cell Android compile is still NOT RUN.

**Safety:** this compile-only task must not assemble/sign/install any APK,
alter OwnerGate, change hearing/voice classes, use Actions/Work, or expose
owner secrets. The eventual owner-bound install/upgrade requires the same
signing identity and separate verification, not merely `:compileLabKotlin`.


## Addendum: CELL-05.9 queue-erasure gate, after verified CELL-05.8 SDK preflight

**Previous gate now closed:** independent Codex SDK report
`review/cell-05-8-sdk-20261012` @
`7c7eac75bfb331b615e19bd0e7b131b3ce16591c`
documents **66 host JVM PASS, 4 Android-stub PASS, 5 GCM-host PASS,
4 journal-race PASS, 6 Python PASS, and Android `:app:compileLabKotlin`
BUILD SUCCESSFUL** for CELL-05.8, on pinned Jarvis
`3b6f51bc741634633671c57396d73cdcd5c52de2`.
These results **do not automatically cover CELL-05.9**.

**New research HEAD** `research/cell-05-9-erase-queue-barrier-20261012` @
`a0f809afad99e8a3098df7eda86985d0afedca03`.
GitHub compare against CELL-05.8 HEAD `9ec96a72...`: eight commits
ahead, zero behind, **only six `cell-research/` files** modified/added.
Relevant differences:
- `BoundedExperienceWriter.eraseHistoryAsync(): CompletableFuture<Boolean>`
  serializes submissions/deletion/close for one writer, invalidates pending
  pre-erase writes by generation, removes queued events, and enqueues a
  deletion barrier after the current in-flight write.
- `SafeExperienceObserver.eraseByUserRequest()` isolates IO errors as false.
- `test_host.sh` now includes `EraseQueueBarrierJvmTest.kt` (8 cases).
- Cell reports standalone `test_erase_queue.sh` **8/8 PASS**, plus
  three extra runs **24/24 PASS**, and observed
  `PRE_ERASE_EVENT_RESURRECTED` with the unsafe direct-erase path.
  Jarvis reviewed GitHub source and diff, **did not rerun these tests**.

**Preflight script** `scripts/preflight_cell_android_compile.sh` repinned
to the exact CELL-05.9 HEAD and extended with fail-closed checks for the
new queue-barrier API and host test inclusion. `test_host.sh` already
executes the 8 new test cases, so the default preflight does not waste a
separate duplicated run of `test_erase_queue.sh`.
The Android build remains **compile-only** in a disposable worktree.

**Open limitations / HOLD:**
- The erase guarantee covers **one writer / one journal / one process**.
  Direct `ExperienceJournal.eraseByUserRequest()` or a second independent
  writer bypasses the coordinator.
- The currently unwired `LabExperienceRuntime.open()` returns a disabled
  session without a writer when initial preference is OFF; no user-facing
  erase mechanism exists in this state. Android lifecycle/erase semantics
  need an explicit tested design before adding a UI button.
- Real AndroidKeyStore, key invalidation, OFF/non-Lab instrumentation,
  emulator/device, actual installation and new Android APK remain
  **NOT RUN** for CELL-05.9.
- TTL is **lazy on access**; OFF means no storage IO and may leave encrypted
  historical bytes on disk. Physical secure erase of flash cannot be promised.

**Next Codex action:** run **once** the updated isolated preflight against
CELL-05.9 with actual Android SDK; stop/fix on the first concrete failure.
Then, as a separate bounded gate in a disposable Android emulator, implement
minimal Lab-only real AndroidKeyStore/OFF lifecycle instrumentation without
installing over the preserved owner-bound A52 APK. Do not combine with
UI, planner, OwnerGate, voice rewrites, CI/Actions, new user APK, or a broad
historical matrix. Report real commands, counts, exact SHAs and whether
an emulator/test package was built/installed. Keep memory **OFF** in Jarvis.
