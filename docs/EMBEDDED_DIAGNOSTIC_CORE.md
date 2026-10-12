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
