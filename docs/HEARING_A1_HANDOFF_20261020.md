# A1 — bounded/cancellable Hearing backend acquisition

Date: 2026-10-20. Base: 6bb84791684af777817ae8bdf29a08761fe5427c.
Branch: codex/lab-workspace-ui-20261019. Checkout: D:/Worktrees/JarvisLab-Build.

## Evidence and change
New regression failed on base: model acquisition must not reserve microphone.
HearingEngine now reserves the microphone only after acquisition. Acquisition has
its own 30s deadline (backendTimeoutMs, independent of capture timeoutMs).
Cancel/timeout completes the caller immediately with an empty cancelled result.
A non-cooperative native factory stays on the existing single worker until it
returns; retries are rejected rather than queued. A process acquisition guard
also rejects replacement engines while that acquisition is outstanding.
An abandoned backend is closed once on its owning worker, before releasing the
acquisition guard. No interrupt, second loader executor, polling or retry loop.
Only a turn which acquired the microphone may release its lease. Lifecycle events
and result delivery are serialized against close; close suppresses callbacks.
Warmup ownership/takeOrCreate remains unchanged: its returned claimed backend is
disposed by the engine if acquisition was abandoned.

## Verification before commit
- test_hearing_engine.sh: 14 scenarios PASS, including cancel, independent load
  deadline, replacement-engine rejection, late disposal and foreign PCM lease.
- test_hearing_capture.sh: 24 checks PASS.
- test_hearing_warmup.sh: PASS.
- test_voice_cancellation.py: JVM PASS (9 stop / 5 normal / 5 cancellation),
  static integration PASS. Initial cp1251 decoding failure resolved by setting
  PYTHONUTF8=1; no source change for environment encoding.
- validate_hearing_integration.py: PASS (static only).
- git diff --check: PASS.
- adb devices: empty. DEVICE TEST not performed.
- Existing Kotlin compiler warnings remain (non-null assertions, parameter names,
  ConfirmationTicketGate data-class copy visibility); not errors in these runs.

Android build and artifact evidence will be recorded separately after committing,
because the portable builder requires an exact committed SHA and clean tree.
No push, Actions, main, OwnerGate, CELL, Shadow or trusted Android path changes.

## Remaining limits / device acceptance
A native factory that never returns cannot safely be killed. At most one such
engine acquisition remains resident; local backend retries are rejected until it
returns, while the microphone remains available to fallback. Decode is still
synchronous on the same worker; its cancellation suppresses late results, but does
not forcibly terminate native inference. Capture timeout remains separate.
No ASR accuracy, native leak, battery/CPU or device lifecycle claim from JVM fakes.

After installing the new Lab APK, re-enable JarvisAccessibilityService. Cold start
voice then STOP during model load; expect prompt stop, no late recognition/UI event
or command. Retry repeatedly and destroy/recreate service: no duplicate loader or
microphone. After the old factory returns, a fresh turn must work. Preserve owner
enrollment gates. On failure capture BUILD_REF, stage/error and timestamps without
owner hashes or secrets. Test timeout, capture and decode cancellation separately.