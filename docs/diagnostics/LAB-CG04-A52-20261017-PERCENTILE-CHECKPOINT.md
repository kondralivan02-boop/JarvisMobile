# JarvisLab CG-04 A52 device diagnostic: latency percentile correction (2026-10-17)

Source: user-provided passive Android 14 A52 self-test for installed Lab build
`a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`. This note does NOT
copy transcripts, model outputs, device identifiers, tokens, or credentials.

## Grounded observations from the report

- OwnerGate AUTHORIZED; RECORD_AUDIO granted; Accessibility and Notification Listener connected.
- App and device: 0.7.0-dev-lab, Android 14 API 34; reported voice mode `running=false` **at self-test time**.
- Lab local tasks recorded state-confirmed receipts for the existing typed readback whitelist; cloud aggregate status remains RETURNED_UNVERIFIED even where one cloud step has a state-confirmed receipt. This is intentional: one confirmed action is not a verified complete multi-step objective.
- Hearing turns=821 errors=0 reflects its own stored counters, not user-labelled wake-word accuracy. SpeechRecognition success=841 errors=60, including NO_MATCH=56. No transcript or correct-wake labelled sample is available. `last_samples=0` / `last_decode_ms=0` are last-turn fields, not proof that all 821 turns failed.
- Cloud task #8 logged IOException at OpenAiClient.postActionPlanOnce, plus WORKER_FAILED and STALE_DISCARDED. Source code marks STALE_DISCARDED when the voice task cancellation/generation/voice-running guard is no longer active in finally; root cause of IOException or cancellation is NOT proven by this report. Rate-limit telemetry 429=0.
- Reported launch-to-listening=1647ms, reported PSS=125MB and available RAM=957MB. Battery and actual wake with locked screen were not measured. MediaProjection BLOCKED without user consent is expected.

## Confirmed metric bug

The original `TaskEvidenceLedger.latencyDiagnostic()` percentile selected
`values[((n-1)*p_num)/p_den]`. With n=3 that reports the median as p90,
understating the slow tail. For n=7 it also omits the largest result.

Observed terminal durations from the diagnostic:

| Route | Sorted durations (ms) | Old p50 | Old p90 | Nearest-rank p50 | Nearest-rank p90 |
| --- | --- | ---: | ---: | ---: | ---: |
| LOCAL | 172,178,203,204,301,425,509 | 204 | 425 | 204 | 509 |
| CLOUD | 3990,4099,8434 | 4099 | 4099 | 4099 | 8434 |

Fix: calculate nearest rank `ceil(n*p)-1` using bounded integer arithmetic
and existing sorted per-task durations. The tests use the exact numbers in
the device report and guard n=1,2,3,4,7,10,11, ties and invalid arguments.
This is a **diagnostics-only fix**, not a claim of improved performance.
With seven and three samples p90 is an unstable descriptive statistic.

## Release and testing scope

- Source parent is the existing CG-04 build HEAD `a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`.
- Changes are limited to latency percentile computation and host tests.
- New independent test: `bash scripts/test_task_latency_percentile_jvm.sh` (19 JVM assertions PASS on Kotlin 1.9 / Java 21).
- The existing `scripts/test_task_evidence_ledger.sh` is updated to compile the new helper and gains the same deterministic regressions; this suite and Android Gradle build must be executed in Codex before making a new APK.
- The already installed owner-bound CG-04 APK is unchanged. No device re-test, APK assembly, signing or merge is claimed for this fix.

Next device testing should label at least 20-30 wake/command attempts with the screen unlocked and locked, compare success/misses, check STOP while a cloud request is pending, and record bounded process RAM and battery measurements. Do not retry dangerous/camera actions to establish wake accuracy.
