# JarvisLab voice recovery and passive microphone diagnostics integration

Date: 2026-10-17. Research/integration branch only; **no new APK is verified**.

Exact base: `e0dc16b58687099898b62676e22cffeb0d915bc0` (`diagnostics/lab-live-microphone-20261017`).
Integration reuses original work instead of reimplementing:
- `730000f0aad85d3c5062e679a04251d41528e645`: TTS terminal initialization failure recovery.
- `10c7f2bfe1ea51fe7eede062d44452c606c89947`: ASR warmup cache miss evidence.
- `e0dc16b58687099898b62676e22cffeb0d915bc0`: passive AudioRecord health and LISTEN_DEFERRED guard events.

## Actual code effects
- Capture session counters, OS-reported microphone silencing (nullable), and bounded fixed-code listen deferrals remain Lab only. No transcript, raw PCM or amplitudes retained.
- After TTS onInit failure, later speech replies cannot strand `pendingSpeech`; listening is scheduled instead, while TTS-initializing replies are still queued.
- `prewarm_miss_ms` now captures empty warmup-cache condition before native model creation; not the cause of cache miss.
- Existing PREWARM_REUSED/WAITED, lifecycle, STOP, epoch, owner authorization and Android action authority are unchanged.
- The Lab build script now invokes both existing passive mic source validator and JVM capture-health test. Existing TTS lifecycle and startup validators also remain mandatory.
- No changes to native model assets, OwnerGate, normal debug/release manifests, cloud/session code, or commercial architecture.

## Validation gates
1. Run `bash scripts/test_capture_health_trace_jvm.sh`, `bash scripts/test_hearing_warmup.sh`, `bash scripts/test_voice_startup_trace.sh`.
2. Run `python3 scripts/validate_lab_live_microphone.py`, `python3 scripts/validate_voice_lifecycle.py`, `python3 scripts/validate_voice_startup.py`; run baseline other validators without weakening them.
3. Run `bash scripts/build_lab.sh` in Android SDK/JDK 17+ environment with protected Lab OwnerGate variables; verify apksigner and exact SHA.
4. For Samsung A52, first confirm JarvisAccessibilityService connected and OwnerGate AUTHORIZED. Then 5 cold/5 warm voice startup reports. For background rearm, swipe Activity from Recents (not force-stop) and try 5 alternating flashlight commands, leaving voice running; upon failure reopen only to collect expanded Self-Test before toggling voice. Collect PCM diagnostics + LISTEN_DEFERRED + TTS recovery + startup stage. No transcript/audio needed.
5. Observe A52 PSS/CPU/battery. Do not infer speedup, immunity to process death, or readiness from host JVM.

**Current fact:** consolidated source in a Git branch; Android BUILD, signed APK, Android runtime and A52 tests NOT RUN for this commit.
