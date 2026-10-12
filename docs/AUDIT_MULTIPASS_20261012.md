# JarvisMobile multi-pass code audit — 2026-10-12

Base: `fix/hearing-offline-voice-20261012` at `f7651121b1893fc087b8db9558444113ca30362b`.
Audit branch: `audit/voice-privacy-lifecycle-20261012`.
No changes to main, installed owner-bound Lab APK, signing, OwnerGate, GitHub Actions,
or the separate research project "Клетка".

## Scope and actual verification

Read current GitHub source and build rules, including authentication/OwnerGate,
voice foreground service + local hearing/backend, wake/STOP, ActionEngine and UI
policy, Accessibility, camera/torch, cloud SSE, conversation/evidence/diagnostic
storage, build scripts and Android manifest. Full Android/Gradle compilation and
physical device testing were NOT performed (Android SDK unavailable).

Host Kotlin/JVM tests were executed on exact GitHub-matching source blobs
(`git hash-object` compared with GitHub tree SHA-1):
- ConfirmationTicketGate + ActionSafetyPolicy: 21 assertions PASS.
- TaskEvidenceLedger + LocalActionEvidence + CompletionVerifier: 25 PASS.
- LocalCommandRouter + VoiceWakePhrase: 30 PASS.
- VoiceDiagnosticSession privacy/expiry/retention: 18 PASS.
- Four suites repeated 10 times: 40 JVM invocations, 0 failures.
All these tests are host-side and do not prove Android UI or microphone behavior.
Additional 12/12 code-location checks verified the changed notification wiring
and 13/13 verified local-only routing guards via GitHub source inspection.
These are static checks, not Gradle compilation.

## Confirmed defects and changes

### FIXED IN AUDIT BRANCH — foreground notification PII exposure (HIGH)
Original VoiceForegroundService exposed up to 60 user-command characters in
`updateNotification("Выполняю: " + command.take(60))` and up to 80 characters
of the TTS reply via `updateNotification(clean.take(80))`. Android may display
these persistent service notification previews on a lock screen. Replaced them
with fixed text ("Выполняю команду…", "Озвучиваю ответ…").
Added `scripts/validate_voice_notification_privacy.py` and hooked it into
`scripts/build_lab.sh`. Need Android notification and lock-screen test.

### FIXED IN AUDIT BRANCH — misleading local-only cloud telemetry (MEDIUM)
Unrecognized voice in local-only mode emitted ROUTE_CLOUD and a CLOUD route
entry *before* being rejected by CLOUD_DISABLED. Moved the local-only refusal
ahead of route recording so the denied task remains UNKNOWN/BLOCKED and is not
miscounted as sent to the cloud. Added a source contract assertion.
No OpenAI request was proven to originate from this code path; the change
corrects evidence classification, not cloud connectivity.

### CONFIRMED, NOT FIXED — high-impact UI target TOCTOU (HIGH)
`ActionSafetyPolicy.confirmationText()` prompts for generic dangerous UI
labels ("Удалить", "оплатить", etc.). But the repeated dispatch safety
check `ActionSafetyPolicy.canDispatch()` enforces camera shutter safety only;
a newly dangerous UI label can pass `canDispatch()` even without a matching
new risk approval. Two actual Kotlin/JVM examples reproduced this using
`Action.ClickViewId("android:id/button1")` and `Action.Tap(1f,2f)` with
freshly observed descriptor "Удалить аккаунт". The live Android action was
NOT attempted. Existing approval tickets hold a specific action/epoch and
a camera approval flag, but do not carry a verifiable generic UI target
confirmation context into dispatch. A correct change must pass the approved
risk target to a fresh pre-dispatch check and preserve already authorized
legitimate actions. Because this touches security and Accessibility, avoid
a quick uncompiled patch: implement and test in isolated follow-up before
any APK installation.

### OBSERVED DESIGN RISKS, NOT YET REGRESSION-PROVEN
- `RuntimeDiagnostics.writeReport()` creates an internal text file on each
  Self-Test; no count/size/TTL pruning is visible. Potential unbounded storage
  after repeated testing. Do not delete existing user diagnostics silently.
- Exact local voice remains dependent on a stored OpenAI session for OwnerGate,
  even though local ASR and local action execution make no planner request.
  Offline execution must NOT weaken OwnerGate.
- ASR nonempty output is not accurate-intent evidence; real A52 recognized
  some wake utterances inaccurately and cloud tasks failed.
- `TaskEvidenceLedger` (32 tasks) and `VoiceTaskTrace` (48 events) are
  process-local. Never treat them as durable exactly-once memory.
- STOP is not guaranteed to be heard while TTS/capture barriers temporarily
  suspend listening. This needs device-level latency verification.
- Several root handoffs/state documents describe older working branches.
  Current branch/commit must be queried from GitHub, not copied from old docs.

## Regression/build controls added

`scripts/build_lab.sh` now invokes:
- `validate_voice_notification_privacy.py`
- `validate_hearing_integration.py`
- `validate_voice_local_only.py`
- host JVM suites `test_voice_local_only.sh`,
  `test_openai_stream_failure.sh`, `test_voice_task_trace.sh`,
  `test_voice_diagnostic_session.sh` (when kotlinc/java installed).

All referenced script paths were confirmed to exist at audit-branch HEAD.
This does NOT prove those scripts run successfully until executed in an
environment containing the full repository and dependencies.

## Next actions, priorities

1. HIGH: implement/verify generic high-impact UI target confirmation
   binding at time of action. Preserve camera-specific confirmation and
   one-time ticket/cancellation semantics.
2. HIGH: run full branch build and lint with Android SDK; verify owner binding,
   signing and APK checksum; preserve previous APK as rollback.
3. MEDIUM: conduct real Galaxy A52 voice/TTS/STOP/microphone and lock-screen
   notification privacy tests for the audit changes.
4. MEDIUM: design explicit bounded diagnostic-report retention without
   deleting previously stored records unexpectedly.
5. Only after isolated device verification consider integration; never touch
   main or merge a PR merely because static tests passed.

Last known installed/tested APK remains `2731cb8` (not this branch).
