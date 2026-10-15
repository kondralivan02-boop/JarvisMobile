# JarvisLab cloud action latency diagnostics — 2026-10-15

Base branch: `feature/cell-current-lab-20261014`; base SHA: `5831072fbc2468030a13f6099e1df63a8fc5c91f`.

Scope: lightweight, bounded, process-local timing recorder for cloud planning and Android action stages, without changing planner logic, budgets, OwnerGate, confirmation policies, CELL, Accessibility permissions or execution outcomes.

In the extended **Runtime Self-Test** report, new `[CLOUD STEP TIMING]` lines identify each planner run, round, action index, phase, elapsed monotonic milliseconds and typed outcome. Stages: screen observation (includes bounded transition polling); package transition check; vision capture when requested; cloud request (includes network, model generation and optional vision retry); action dispatch; typed local evidence; mandatory UI settle pause.

Limitations: a sent gesture does not verify UI state; `TARGET_OBSERVED` confirms only matching foreground application package after OpenApp/OpenNotification. It cannot confirm multi-step completion or media playback. No transcript, model response, app names, screenshot, tokens or exception messages are retained. It is not CELL or persistent storage. It does not provide separate network versus model inference timings.

Local standalone JVM regression: `bash scripts/test_agent_step_telemetry.sh`. Host tests must be rerun after checkout; do not claim `assembleLab` or `lintLab` passed unless they were executed.

Recommended next A52 test: ensure JarvisAccessibilityService connected, CELL OFF; execute (a) Settings/Home/JarvisLab and (b) VK X/open music request, then *without restarting the Android process* immediately export extended Runtime Self-Test. Compare `CLOUD_REQUEST`, `SCREEN_OBSERVATION`, `ACTION_DISPATCH` and `UI_SETTLE` durations and all `ACTION_EVIDENCE` lines. Never interpret package transition or dispatch as proven playback. No new APK has been produced by this code-only commit.
