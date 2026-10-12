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
