# Read-only audit and data-analysis path

## JarvisLab: starting point

The inspected source baseline is `feature/lab-unified-task-pipeline-cg04-20261017`, `a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`, **not** `main`. There is a separate later voice-specific branch `fix/lab-voice-rearm-after-speech-20261017` with `cb2dc45a21764f2c51b6cf6f42229ba51e3b4b43` and a separate `feature/cell-current-lab-20261014` with `5831072fbc2468030a13f6099e1df63a8fc5c91f`. These are *not merged here*. Freshness must be rechecked per task.

Start here: `app/src/main/java/io/jarvis/mobile/voice/VoiceForegroundService.kt`, `app/src/main/java/io/jarvis/mobile/hearing/NeuralSpeechSegments.kt`, `cell-contract/src/main/java/io/jarvis/mobile/cell07/`, `app/src/lab/java/io/jarvis/mobile/agent/runtime/cognitive/`, `app/src/main/java/io/jarvis/mobile/security/OwnerGate.kt`, `app/src/main/java/io/jarvis/mobile/agent/AndroidOperationAuthority.kt` and their tests. Read actual code; these file paths are leads, not conclusions.

Review order: voice lifecycle and STOP -> native operation authority -> context vs permissions -> CELL persistence/retention/erase -> Cognitive Core isolation -> lifecycle/process death -> bounded memory/CPU and observable logs. For cross-branch findings, state branch and SHA on **every** assertion; do not assume one running APK.

**Security gates:** `Memory != Permission; Context != Command; History != Current State; Intelligence != Authority`. Expired or historical context must not create permission. Secret, owner identity, token, local contacts, audio and full transcripts must not be uploaded as unredacted diagnostics.

## Observability without paid API

For a diagnostic task, accept sanitized CSV/JSON with a version/commit, duration, timestamps, errors, latency, PSS/RSS if collected, dropped wake events if collected, STOP trace if collected, and scenario tags. A field not recorded is UNKNOWN.

- Voice: command wake success/fail by scenario, recognizer error distribution, time to listen, TTS stop and rearm, foreground service lifecycle. Bound retries, logging, buffers.
- Bodycam: frame-time distribution, p50/p95/p99, 1% low FPS, test duration, stutters, capture settings and game version; compare like-for-like sessions.
- MLBB Fenrir: per-interface DNS/timeouts/HTTP success, latency distribution, jitter, sample count and VPN state; do not claim matchmaking control from network probes.
- NetworkClient: per-route DNS and connection error classes, timeouts, anonymized protocol/packet metadata; no keys or real user payloads.

Use ChatGPT's native data analysis for aggregates and plots. Do **not** enable telemetry or a background collection service as part of this runbook. Results must name input files and exact statistics; no "PASS" without measured evidence.

## Audit output required

1. Factual source map (`path:lines` and SHA).
2. Confirmed problems vs inferred risks vs insufficient evidence.
3. Safety gate and Android 14 process-recovery observations.
4. Independent GO / CONDITIONAL GO / NO-GO with blockers.
5. Narrowest safe next test. No new architecture by default.

For peer-review handoff, deliver `AUDIT ONLY` with exact source commit and sanitized code archive. Do not provide only paraphrases from previous chat sessions.
