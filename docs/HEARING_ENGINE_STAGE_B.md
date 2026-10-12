# Hearing Engine: design and implementation plan

Branch starts at e133c7f; rollback is disabling the Lab-only experimental capture switch, then using the original SpeechRecognizer path. No owner/security/routing changes.

Stage B: one opt-in 1-second AudioRecord PCM16/mono/16kHz probe per voice-mode start. 16k sample ring (32KiB), 320-sample blocking reads, bounded duration. Worker creates/starts/reads/stops/releases AudioRecord; stop scheduler unblocks read. UI never joins. STT starts only after source release; TTS is deferred until release. STOP/destroy invalidate UI callbacks, clear memory and close executors. Default voice remains original STT. Probe is not ASR and does not receive commands or claim wake detection.

Implementation order: pure bounded ring + fake-source lifecycle tests; Android source; foreground calling path and rollback switch; targeted voice regressions; owner-bound compile/lint and certificate check.

Stage C model blocker: official models page and https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip returned HTTP403 in Codex. Official vosk-android-demo references vosk-android0.3.75 and JNA5.18.1. Vosk API COPYING is Apache2. Model license/weights/native runtime have not been obtained or validated; none is bundled. Vosk small RU is a candidate (user-provided 45MB/Apache2 description), not a functioning backend. Alternative sherpa-onnx would add native runtime and separately licensed models; Whisper would add substantially larger inference/resource obligations. Neither is justified before measured capture/4GB-device data. No guessed dependency or mirror.

AudioRecord reference: https://developer.android.com/reference/android/media/AudioRecord
Microphone FGS: https://developer.android.com/develop/background-work/services/fgs/service-types#microphone
PCM exists only in bounded process memory; no disk/upload. Buffer size is not process PSS; device CPU/battery/microphone behavior remains unmeasured. No audio processed during TTS. Android suspend/scheduling can defer timers; resource release before fallback is mandatory.

Training Report design (not transport implementation): derive only bounded technical counters from existing ledger/trace; transcripts require per-session opt-in. Without configured secure endpoint export is DISABLED; no new network calls/telemetry. A future approved transport would queue redacted reports in private storage with size/TTL limits and bounded retries; credentials via protected configuration, never chat. Auto report generation is not model training. It does not block capture prototype.

Implemented partial C: bounded energy segments with160ms preroll,3 loud frames,10 quiet frames and3s max segments; capture probe is still capped1s. This is a heuristic noise/energy gate, not validated human VAD. No segment drives actions or wake logic; segments are zeroed/discarded after technical counts. Existing wake phrase and ON/OFF handling unchanged. Provider confidence0.0 remains a reported score, never interpreted as measured accuracy.

Source checks used official AOSP Android14 AudioRecord.java (aosp-mirror/platform_frameworks_base tag android-14.0.0_r1): blocking read, stop/release and PCM APIs. No new FGS/permissions/services. Global capture lease prevents two prototype instances; existing UI cancels one-shot dictation before voice mode. Native provider/capture overlap and actual release timing still require device verification.

Model loading/inference and real offline wake/ASR remain BLOCKED/not implemented. This APK provides Stage B capture and original STT fallback, not a new Russian recognizer. Training report transport remains design-only; no endpoint configured and no exporter added.
