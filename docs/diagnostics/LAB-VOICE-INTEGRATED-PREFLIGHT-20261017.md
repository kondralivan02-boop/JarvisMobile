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

## Host verification checkpoint (2026-10-17)

Run against **GitHub-blob-identical Kotlin production sources and tests** from this branch, independently compiled using Kotlin 1.9.0 + Java 21 (no Android runtime):

- `VoiceStartupTraceTest.kt`: **24 assertions PASS**; Git blobs `087faf6d2b6f49433f5cab8a232aef091851b0c2`, `94c5c11bce640ee56841b1bda46c32340f83714c`.
- `CaptureHealthTraceTest.kt`: **30 assertions PASS**; Git blobs `270b3e29a68809ec76097b438775e525430adf27`, `47ca6eeb8d072c6db367f5feaa565720ba99df0a`.
- `SpeechTurnRecoveryGateTest.kt`: **16 assertions PASS**; Git blobs `88fa5551a5b5f2f8c37e063d9acd4c9832319af8`, `e2673efdf85fba744a5fcaa8c6b5ab1a0b34402b`.
- `HearingWarmupTest.kt`: PASS in **5 consecutive runs**, compiling the actual `HearingBackendWarmup.kt` (`3052cc4b5f36b1502faf31ec73deba9a818cbf69`) and its actual test (`1d524f5cc6109ff1677802ec25115f717c4374b6`), with only the Android-independent `HearingBackend` interface mirrored as a host stub. This is not a whole HearingEngine test.
- Additional 24 integration source-contract conditions evaluated from the exact GitHub tree: PASS. This check was a read-only source inspection, **not** execution of the repository's Python validators.

An actual gap was found: `scripts/build_lab.sh` ran the startup and PCM tests but omitted the existing `scripts/test_speech_turn_recovery_jvm.sh`. The build script now runs this suite in its Kotlin/JVM preflight (only when `kotlinc` and `java` are present).

**Blocked:** no Android SDK, Gradle wrapper checkout or connected Android device in this environment; shell Git cannot resolve the private GitHub host. The GitHub connector supports verified read/write but cannot run a Gradle build. Full Python validator suite, `:app:assembleLab`, `:app:lintLab`, signing and A52 test were **NOT RUN**. No owner-bound APK was created; no protected owner SHA values were requested, exposed or embedded.

## Additional validator compatibility correction

The combined source changed `AndroidPcmSource.kt` from the whitespace-less
`record.recordingState==AudioRecord.RECORDSTATE_RECORDING` to the equivalent
`check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)`.
The previous `scripts/validate_voice_startup.py` asserted the obsolete literal
string, which would fail before Gradle even though the actual runtime state
guard is still present.

The validator now requires the **guarded `check(... == ...)` expression**
using a whitespace-tolerant regular expression. It does not loosen the invariant:
missing guard, negated comparison, wrong state and logging-only checks remain
rejected. A host-only fixture test covers these negative cases. This is a
static source-contract repair, **not** a phone capture or build result.
