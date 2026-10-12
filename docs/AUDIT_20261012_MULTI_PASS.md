# JarvisMobile focused multi-pass audit — 2026-10-12

Scope: branch `fix/hearing-offline-voice-20261012` at
`f7651121b1893fc087b8db9558444113ca30362b`.
All fixes isolated to `audit/voice-privacy-20261012`.
Read source through the private GitHub connector. No main/stable edits,
PR merges, GitHub Actions, owner secrets, APK build or device commands.

## Actual fixes in audit branch

1. **Voice notification privacy**: `VoiceForegroundService` no longer puts
   the user's voice command (first 60 chars) or TTS answer (first 80 chars)
   in the Android foreground notification. Only fixed neutral statuses.
   Regression: `scripts/validate_voice_notification_privacy.py`.
2. **Stale notification cancellation lifecycle**: `ACTION_CANCEL_COMMAND`
   now calls `stopSelf()` when `running=false`. Prevents an obsolete
   notification PendingIntent from starting and leaving an idle service.
   Source contract added to `scripts/validate_voice_lifecycle.py`.
3. **Truthful local-only telemetry**: an unmatched voice command in Lab
   `local_only=true` is marked `CLOUD_DISABLED/BLOCKED`, not falsely
   `ROUTE_CLOUD`. It stays `UNKNOWN/BLOCKED` in `TaskEvidenceLedger`.
   The optional private speech diagnostic gets Stage.CLOUD_DISABLED, but
   does not log the rejected command as a cloud request.
   Contract updated in `scripts/validate_voice_local_only.py`.
4. **Build regression coverage**: `scripts/build_lab.sh` now includes
   hearing/offline/privacy static validators and the small local-route and
   SSE JVM regression tests (if host Kotlin/Java are installed).

No OwnerGate, Android action dispatch permissions, microphone models, stable
variants or model hashes were changed by this audit.

## Checks actually executed

- Four exact Kotlin source/test files restored from GitHub; verified their
  Git blob IDs: Action=6f61c352, LocalCommandRouter=6a292a08,
  VoiceWakePhrase=9d42111e, LocalOfflineCommandsTest=0de677a8.
  Actual `kotlinc` compilation, then three JVM runs: **30/30 PASS each**.
- Exact OpenAiStreamFailure source/test blobs verified against GitHub
  (16866a47/a0231ac4). Fresh `kotlinc` compile, JVM: **5/5 PASS**.
- New Python privacy validator blob verified against GitHub (af10b9b6)
  and parsed with `python3 -m py_compile`: PASS.
- Read-only static source checks carried out using the GitHub connector:
  16/16 security/privacy predicates; 24/24 hearing/lifecycle predicates;
  20/20 task/storage predicates; 15/15 model/build predicates;
  8/8 inactive-service/notification predicates and 9/9 blocked-routing
  predicates. These are ad-hoc structural assertions, NOT execution of the
  entire repository validator suite.
- All 22 Python/Bash script paths invoked by `scripts/build_lab.sh` were
  checked against the actual repository tree and exist.
- Exact `scripts/build_lab.sh` blob (55c92608) restored and passed
  `bash -n` with no execution of the build.
- A separate targeted confirmation-safety JVM harness ran **21/21 PASS**
  using the exact repository classes Action, ActionSafetyPolicy,
  AgentCommandCancellation, ConfirmationTicketGate (all Git blob IDs matched).
  Covered single-use approval, wrong action, cancellation epochs, 120-second
  expiry, shutter privileges and 12-thread concurrent consumption.
- A separate targeted task-evidence JVM harness ran **25/25 PASS**
  using exact Git blob-matched Action, VoiceTaskTrace, LocalActionEvidence,
  TaskEvidenceLedger and CompletionVerifier. Covered typed receipts,
  false-success suppression, cancelled/terminal immutability, bounded task
  history, privacy of failure content, and concurrent writers.
- Newly modified VoiceDiagnosticSession (Git blob 1e05b1f6) compiled on JVM
  and passed a separate **7/7** check of CLOUD_DISABLED recording, no false
  cloud command, generation guards and explicit retention/cancel behavior.
  These three are audit-authored focused harnesses, not the repository's
  complete original test scripts.
- Confirmed isolated audit branch is ahead of base with no behind commits.

## Confirmed remaining defects and limitations

1. **OpenAI telemetry is semantically misleading**:
   `AgentRuntime.executeLocal` calls
   `OpenAiCommandMetrics.record(requestCount=0)`, which increments
   `commands` even for a purely local action.
   Conversely `AgentRuntime.plan` records metrics only after
   `orchestrator.run` returns; thrown cloud exceptions can leave all
   counters at zero despite attempted network calls. Device log with five
   cloud failures and `commands=0` is consistent with this code.
   Fix requires separate attempted/succeeded/local counters and tests.
2. **Unbounded diagnostic report files**: `RuntimeDiagnostics.writeReport`
   writes `files/diagnostics/jarvis_diagnostic_*.txt` without an enforced
   count/size/age cap. Do NOT delete historical user reports without
   approving retention policy.
3. **Unbounded SSE accumulation**: `OpenAiClient.readSseText` appends
   streamed text to a StringBuilder without a maximum response size.
   A runaway stream may exhaust memory. No device reproduction and no
   cloud-path change in this audit.
4. **Voice STT accuracy**: 2026-10-12 A52 report (installed
   `2731cb8`) had 30 local cycles/0 reported backend errors but wrong
   word hypotheses. This is NOT 30 correct commands. Audio can be missed
   while capture is released for segment decoding; battery/continuous
   reliability not measured.
5. **Limited state verification**: `LocalActionEvidence` awards
   STATE_CONFIRMED for exact torch/volume readbacks, not for arbitrary
   UI intent dispatches. Keep RETURNED_UNVERIFIED distinct.
6. **Existing auth dependency**: even with offline voice inference,
   Android actions still require the previously saved owner-bound
   OpenAI session; do not bypass OwnerGate.
7. **Local-only scope**: spoken cloud planning and startup model lookup
   are blocked in this mode. Typed ChatGPT operations and Android system
   SpeechRecognizer fallback may still use network.
8. **Build preflight restrictions**: `build_lab.sh` permits an
   enrollment-only APK unless both protected Lab owner hashes are set;
   comparing the upgrade certificate with a previous Lab APK requires
   `JARVIS_LAB_PREVIOUS_APK`. Run `lintLab`, verify package/signature,
   SHA-256 and protected config before any owner-bound installation.
9. **No Android evidence for these fixes**: this audit branch has not
   been compiled with Android Gradle, signed, installed, or tested on A52.

## Device/runtime anchor

Last actual device report: 2026-10-12 11:03:33, APK `2731cb8`,
`OwnerGate AUTHORIZED`, Accessibility and Notification Listener connected,
PSS 189MB, memory low=false; five failed cloud tasks, zero confirmed
Android actions. Old owner-bound Lab artifact:
`JarvisLab-hearing-owner-2731cb8.apk`, 52,913,465 bytes,
SHA-256 from the artifact's published checksum file:
`84795ce88d3b7399313508b556e35e512c491440bf012d7afe1f59fa6c377823`.

## Next evidence gate

When an Android SDK/JDK 17 environment and protected owner binding are
available: use the HEAD of this isolated branch; run the added validators,
Kotlin regressions, `assembleLab`, `lintLab`, `apksigner` and version
checks. Verify the signing identity against the installed owner-bound Lab
APK, checksum the final APK and test actual notification privacy, cancellation,
wake/STOP, torch and local-only routing on A52. Preserve previous APK.
Do not merge this branch into parallel «Клетка» work or stable/main.
