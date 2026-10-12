# Embedded Jarvis Diagnostic Core: stage 1

Baseline: `dc8d3219936585c5e726c300be89f1c4d5dc37ff`.
Branch: `feature/embedded-blackbox-diagnostics-20261012`.

## Scope

This change adds an **on-demand**, passive `Диагностика` control replacing the existing Self-Test button (not adding another button) to the
existing JarvisMobile settings panel. It uses the same `RuntimeDiagnostics`,
`VoiceTaskTrace`, and `TaskEvidenceLedger` as Self-Test.

The report contains the existing Self-Test plus:
- Up to 48 event records, with process-relative monotonic offsets, task ID, stage,
  evidence and numeric platform error code.
- Up to 32 task ledger records, with route, status, evidence, elapsed time,
  terminal duration and confirmation flag.
- Explicit explanations of what is **not** measured or verified.

It is copied to the clipboard and written to the existing app-internal
`files/diagnostics/` directory. No standalone app, new background service,
permission or owner-binding change is introduced. No action is executed by this
diagnostic.

## Privacy and retention

The new export contains no speech transcripts, recordings, model replies,
command arguments, credentials, contacts or screen contents. It only exports
already bounded in-process records. Exporting to the clipboard is an explicit
user action and might make the report visible to the clipboard provider.

## Important limits

This first stage does **not** identify exactly what SpeechRecognizer heard,
inspect recognition alternatives/confidence, or prove what the cloud planner
executed. `MODEL_RETURNED/RETURNED_UNVERIFIED` is not success evidence.
Further instrumentation should be opt-in, separately reviewed and bounded.

## Targeted verification once Codex is available

Run these tests in the project's approved Codex environment:
- `bash scripts/test_voice_task_trace.sh`
- The project's existing TaskEvidenceLedger JVM test script.
- `bash scripts/validate_runtime_diagnostics.py`
- `git diff --check`
- Applicable Gradle compilation/lint before claiming an APK is buildable.

Real phone checks after a signed owner-bound lab build: confirm
`JarvisAccessibilityService` is enabled, open Settings -> `Диагностика`,
inspect the copied output and verify that all original passive Self-Test checks remain included. Do not replace the verified `dc8d321` APK without those checks.

## Stage 2: opt-in speech investigation (same button)

The single `Диагностика` control opens a small Russian-language menu:
- Copy the current full passive report (unchanged background self-test).
- Explicitly start a **120-second** speech investigation.
- Finish and copy the extended report with transcribed STT hypotheses, numeric
  confidence scores when Android provides them, wake/window routing and
  sanitized action-type evidence; or cancel and discard it.

The temporary raw speech section is **never written** to the app's internal
diagnostic files. It is appended only to the user-triggered clipboard export.
Recordings of actual audio are not created. No transcript capture is active
until the owner explicitly chooses it; bounded text remains only in the running
process; capture stops after two minutes, and the bounded report can be
collected for another three minutes. Both windows are checked on the next
event/menu interaction, without timers or background services. Cancelling,
exporting, report-expiry or process death clears the report. Avoid speaking passwords, payment details or other
sensitive information during the opt-in test. Inspect exports before sharing.

Planner events are limited to the **voice** command identified by task ID.
Text-chat planning events are not mixed into the voice journal.
The planner trace includes round number, action *type*, and the existing typed
`LocalActionEvidence` classification. It deliberately excludes model replies,
action arguments, contact names, exception messages and screenshots.
`RETURNED_UNVERIFIED` does not prove a phone action succeeded. The number
of requested cycles is **not** yet independently checked.

Targeted next checks in approved Codex/Work environment: Android compile,
`scripts/validate_runtime_diagnostics.py`, JVM test for diagnostic session,
existing voice/lifecycle validators, and then exactly one real-device capture
without secrets. This commit alone is not a tested APK.

## Stage 3: flashlight direction and proof

The diagnostic captures the safe Boolean `SetFlashlight(enabled=true/false)`
for both local and voice-cloud actions, linked to the voice task ID.
Other Android action parameters remain excluded. The evidence is still
`STATE_CONFIRMED` only when the existing `LocalActionEvidence` logic
recognizes the Android torch confirmation string. The report must not
claim that a requested number of cycles was completed merely because
the model returned text.


## Stage 4: repeated wake address during the open command window

Confirmed baseline bug: in the 10-second follow-up window the foreground
service previously sent the whole `raw.trim()` to the exact local router.
Consequently `Джарвис, выключи фонарик` was routed to CLOUD instead of
matching the local torch-off command. The new pure helper
`VoiceWakePhrase.commandWithinWakeWindow` strips a *valid leading wake*
only in this window. A wake-only repetition refreshes the same 10-second
window without executing an empty command; a phrase without wake is still
accepted only while the window is valid. After expiry the normal wake
requirement is unchanged.

The existing `VoiceWakePhraseTest.kt` now covers the three flashlight
utterances, the repeated wake-only case, follow-up without a wake, and
ordinary wake-required behavior after expiry. These are **authored test
cases, not executed PASS results** until run in the approved cloud Codex
environment. No speech recognizer, owner gate, permission, confirmation
policy, or installed APK was changed.


## Stage 5: diagnostic export reliability

A pre-build review found two concrete problems:
1. The Python runtime contract validator referenced `orchestrator` before
   assigning it, which would raise `NameError`. The assignment now precedes
   the `SetFlashlight` assertion.
2. The diagnostic menu consumed a private speech capture **before**
   `RuntimeDiagnostics.runDetailed()` and Android clipboard copy succeeded.
   The menu now freezes the capture and preserves a bounded, in-memory snapshot
   until a successful clipboard operation. Failure leaves it available for
   retry (subject to the existing retention deadline). Only after clipboard
   success is the sensitive trace discarded.

No extra app, button, permission or persistent speech storage is introduced.
The changes are code-reviewed and the regression test is authored; they are
**not** claims of Android compilation, JVM test execution or device verification.


## Field acceptance: fully functional owner-bound JarvisLab (2026-10-12)

The previously built, owner-bound diagnostic APK corresponds to code commit
`17cb4de5a8d0222a04354c9ce8a3e75575864f6d` (`io.jarvis.mobile.lab`).
The separate build agent reported an actual Gradle `BUILD SUCCESSFUL`,
targeted JVM/validator PASS, `lintLab` 0 errors / 9 warnings, one verified
v2 signing identity consistent with the previously installed lab, and this
APK checksum:

`f7648afa5dfe73b3230ca21e13e03023035438a8b866372793797ae36e9f49df`

APK name in that agent's cloud workspace:
`JarvisLab-embedded-owner-17cb4de.apk`. The workspace path is not a
public URL or evidence that the file is currently available here.
**No Samsung runtime test of this exact APK has been reported.**

**Core acceptance invariant:** the assistant stays fully functional. Never
substitute an enrollment-only/bootstrap diagnostic shell for the owner's
regular Jarvis, and do not disable command processing merely to simplify
testing. Keep existing OwnerGate and local confirmation policy, secrets,
application ID and signing identity. No key rotation or re-enrollment as part
of diagnostic acceptance.

**One short real-device test (not an automated restriction):**

1. Obtain the existing owner-bound APK artifact from its originating cloud
   task and verify its SHA-256 before installing. Preserve the verified
   `dc8d321` version for recovery; never silently overwrite the stable branch.
2. On the Samsung A52 after any APK update, re-enable
   `JarvisAccessibilityService`. Verify the new app reports
   `security=LOCKED` and `OwnerGate=AUTHORIZED`; `LOCKED` means
   owner-bound mode, **not** a disabled assistant.
3. Test the *ordinary assistant first*, before any opt-in speech capture:
   say "Джарвис, включи фонарик", then "Джарвис, выключи фонарик";
   observe the actual torch state for both. Check a simple normal assistant
   reply and compare a local voice command to the corresponding text command.
4. Open the existing single `Диагностика` control, start the 120-second
   optional recording, and repeat a **controlled** flashlight sequence such
   as "Джарвис, два раза включи и выключи фонарик". Observe each real state
   transition; do not infer repetitions from model text. Finish/copy the report
   while the 180-second review window is valid.
5. Check the correlated `taskId`, STT alternatives, LOCAL/CLOUD route,
   planner round, flashlight on/off dispatch, typed action evidence, and
   any `BUSY`, `AUTH_MISSING`, `OWNER_DENIED` or `ERROR_NO_MATCH(7)`
   events. Remove personal phrases and identifiers before sharing a report.

**Interpretation and unresolved design limitation:**

- `VoiceTaskTrace` keeps only the last 48 process-local events and
  `TaskEvidenceLedger` only the last 32 task snapshots; those are bounded
  excerpts, not cumulative proof of all completed actions. The separate
  speech success/error counters are persistent. A cloud
  `MODEL_RETURNED/RETURNED_UNVERIFIED` task is **not** confirmed Android
  execution, even when the explicit temporary trace shows individual typed
  action outcomes.
- Source inspection of `VoiceForegroundService.executeCommand` at
  `17cb4de` confirms the local fast-path is matched before OpenAI session
  retrieval **but still requires a saved OpenAI session and OwnerGate
  authorization before dispatch**. Thus a missing session can prevent even a
  local flashlight command; the diagnostic records `AUTH_MISSING`. This is
  an existing execution-policy dependency, not a new diagnostic restriction.
  It should be evaluated from device evidence before proposing an offline
  owner-authorization design. Never solve it by bypassing OwnerGate or
  embedding secret values.
- A real phone test must verify that opt-in diagnostics do not interrupt
  normal voice execution. If a failure is observed, keep the working
  `dc8d321` installation recoverable and debug the observed event chain,
  rather than disabling Jarvis features.
- This documentation-only checkpoint does not modify APK code and
  does **not** invalidate the previously built `17cb4de` artifact.


## Stage 6: per-action evidence from fully functional voice commands

The bounded passive task ledger now counts typed Android action receipts,
separately for each voice task: `actions_total`,
`actions_state_confirmed`, `actions_unverified`,
`actions_blocked`, `actions_failed` and `actions_cancelled`.

LOCAL calls count their existing actual action result. The CLOUD voice
orchestrator records each actual typed Android action result, but only with
a non-null voice task ID; text-chat actions are not misattributed to voice.
A final model answer **does not** prove successful completion of an entire
multi-step command, even when two individual receipts have state evidence.

Counters include no speech, action arguments, contacts, tokens or result
messages. The ledger remains a process-local ring of up to 32 tasks, not
a historical all-time statistics database. No Android action execution
logic, OwnerGate rule, approval gate, action budget, authentication
policy, signing configuration or APK is changed.

**Verification pending:** JVM test cases and Python validator updated in
source, not executed by this GitHub-only editing session. A new APK has
not been built. The earlier reported `17cb4de` APK (if available) is
from a prior commit and does not contain this instrumentation.


## Samsung A52 runtime UI defect: diagnostic menu hidden (2026-10-12)

A screenshot from the owner-bound `2bc7f31` Lab build shows the existing
`Диагностика Жарвиса` dialog displaying its explanatory message and only
`Закрыть`. The primary `AlertDialog.Builder` used both
`.setMessage(explanation)` and `.setItems(choices)`: Android chooses its
message content over the selectable list, making diagnosis/export unreachable.

Fix: the **primary** dialog presents its `.setItems(choices)` menu without
`.setMessage`. Starting the optional private speech capture now opens a
**separate consent dialog** with the existing privacy notice and explicit
`Начать` / `Отмена` actions. The 2-minute capture/3-minute retention,
normal passive report, copy, OwnerGate, Android actions and assistant voice
execution are unchanged.

A source-level validator checks both dialogs remain separate and that
`VoiceDiagnosticSession.begin()` is only reached after consent.

Status: source fix only. Reproduced UI symptom is from the provided device
screenshot; the corrected menu has **not** been compiled, built or
device-verified in this session. The APK displaying the bug remains
`2bc7f31`; building and installing the fixed commit is required for proof.
