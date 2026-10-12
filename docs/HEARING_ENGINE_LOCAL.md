# Local hearing design and execution plan (2026-10-12)

Continue 10203e4 in the existing hearing branch. Replace opt-in one-second capture with opt-in utterance-based local Russian recognition; keep system STT as an explicitly configurable fallback. Default remains system STT until device validation.

AudioRecord PCM16 16kHz -> Silero neural VAD -> bounded streaming Zipformer utterance -> existing VoiceForegroundService final-result / wake / STOP / confirmation / router path. No direct actions from backend. No expanded wake aliases. A final ASR transcript is a hypothesis, never proof of action success or accuracy.

One process capture lease. Blocking AudioRecord read and model load/inference stay off main; cancellation stops the captured source asynchronously. Source release precedes final callback/fallback/TTS. Main callbacks check service generation; close suppresses callbacks and releases native models on worker. No PCM files/upload, no transcripts in technical counters. Utterances limited to ten seconds; overflow is discarded, not dispatched as a partial command. VAD probability is not ASR confidence.

Use sherpa-onnx official release 1.12.14 JNI/AAR and official ASR model release only after provenance/license checks; Silero VAD via same native runtime avoids two inference libraries. Lab-only native dependency/assets, stable application retains old path. Fixed hashes in reproducible model preparation script. Native/backend absence is a real error, never a fake recognized phrase.

Implement backend contracts and deterministic lifecycle/segmentation tests; run actual decoder against licensed bundled examples and synthetic Russian samples if tooling available; integrate into existing service and configurable rollback; targeted regressions; one owner-bound assembleLab/lintLab; signature comparison and private artifact publication.

Training transport remains disabled without configured secure channel. Diagnostics store bounded numeric load/decode/audio/error counts and current/max process memory, never audio or command text. False activation and missed-command rates require human-labelled trials, not inferred from confidence or silence.

## Implemented selection and measured evidence

Final backend is **Silero v5.1 + Russian streaming Zipformer small Vosk INT8 (2025-08-16)**, through official sherpa-onnx **1.12.14** AAR only. ONNX Runtime native version is **1.17.1**. CPU provider, two ASR threads and one VAD thread. Native code and weights are SHA-256 pinned; model/native assets are Lab-only and prepared by `scripts/prepare_hearing_models.py` (also a preLabBuild dependency). No runtime downloads.

This experimental Lab packages only `arm64-v8a`, matching Galaxy A52. The first universal APK was 131060241 bytes because it bundled four native architectures, exceeding GitHub's 100 MiB Git-file limit for the authorized private artifact branch. Lab-only ABI filtering removes unused binaries without changing models, signing or stable variants. It is not an x86 emulator APK.

Model attribution/license: `app/src/lab/assets/licenses/HEARING-NOTICES.txt`. Silero MIT and sherpa Apache-2.0 were read from exact upstream tags. The Vosk publisher's specific streaming-model card (Apache-2.0) was supplied by the task handoff; direct HF retrieval is blocked in this cloud environment. The official export README links that exact card. This is distinct from older vosk-model-small-ru-0.22. Runtime license cannot substitute for model license.

Whisper tiny INT8 was explored while streaming-model license was unresolved. Official MIT license was verified. It required about 99 MiB of weights and ~322 MiB peak host process RSS; synthetic eSpeak commands were not correctly decoded. It is NOT packaged. The final Russian model is about 27 MiB and retains one inference runtime. eSpeak synthetic audio was also poorly recognized by the Russian model (known quality limitation, not PASS). No wake aliases were broadened to match errors.

Full neural pipeline initially cut natural fixture 0 at 7.072 s (`я тебя люб` instead of `я тебя люблю`). Silero v5 uses 64 context samples preceding each 512-sample frame; context is now explicit. Segmentation uses 320 ms preroll, 96 ms speech onset, 1.28 s trailing quiet, and a **10 s / 160000-sample hard cap**. Overlong utterances are discarded until silence, never routed as clipped commands. VAD tail requires sufficient silence in fixtures (two seconds added by harness); the harness resampling length multiplies in Double to avoid integer overflow.

The runtime uses the streaming model on bounded completed segments: microphone release precedes decoding and callback, so audio spoken during decoding can be missed. This is an explicit limitation of this experimental first integration. It is not continuous zero-gap streaming. Typical host inference was 60–300 ms plus 1.28 s endpoint wait; actual A52 latency, CPU, battery and memory remain unmeasured. Further streaming capture/decode work must preserve bounded backpressure and cancellation.

Seven strict host fixtures passed normalized transcript and existing wake/STOP routing checks: two natural examples distributed in the official ASR archive (reference annotations in test), plus five synthetic Piper phrases (ON, OFF, STOP, wake-only, no-wake). Silence rejected by real Silero. Host JVM RSS peak approximately 216 MiB, including JVM and models, not Android PSS. Test synthetic generator was official sherpa Piper Irina, temporary host-only; its card reports unknown dataset license. Neither TTS weights nor generated audio are distributed in APK or Git. Synthetic correctness is not user/device accuracy or a false-activation-rate estimate.

Tests:
- `bash scripts/test_hearing_engine.sh`: deterministic fake source/backend lifecycle, cancellation, missing model, exclusivity, zeroization, segmentation limits.
- `bash scripts/test_hearing_capture.sh`: retained capture regression.
- `python3 scripts/validate_hearing_integration.py`: static wiring/privacy, not runtime proof.
- `SHERPA_HOST_LIB=/path/to/official/1.12.14/lib bash scripts/test_hearing_real_decoder.sh /absolute/path/0.wav /absolute/path/1.wav`: actual native VAD + decoder; archives/hash pins in lock JSON. Optional labelled synthetic fixtures are named in test. Incorrect nonempty output fails.

Lab settings: local Russian hearing switch is opt-in; system fallback defaults enabled and can be disabled. Settings take effect at the next listening turn; restarting voice mode clears a backend failure latch. Fallback only handles backend failures, not low recognition accuracy. Nonmatching wake phrases never trigger ordinary actions. STOP still precedes busy filtering. No ASR confidence is presented as accuracy. Shared cancellation epoch also suppresses results after New Chat. UI TTS is delegated to the service while voice mode runs, so it uses the same microphone-release/TTS barrier. Capture/model/inference/close stay off main; native inference is not forcibly interrupted, but its cancelled result is discarded.

Technical diagnostics store only numeric turns/errors/samples/load/decode/Java and native heap observations. Silence can end a 30-second capture turn without an error or command. False activations/misses require labelled A52 trials. No training transport or audio persistence.
