# Lab voice clarification shadow, 2026-10-19

This is a **read-only observation adapter**, not an interactive voice feature.

The existing foreground voice service calls `VoiceClarificationShadow.observeAccepted`
only for a command accepted by the existing wake-name or wake-window gate.
STOP and service destruction clear its process-local token. It is gated by
`.lab`, `LOCAL_BRAIN_SHADOW_ENABLED=true`, and an explicitly installed
LocalBrain shadow sink. Both the build flag and the UI switch default OFF.

The first exact utterance is one of `убавь громкость`,
`уменьши громкость`, or `сделай громкость тише`. A separately
wake-accepted second turn, such as `на два деления`, can fill the
missing 1..10 quantity within 10 seconds. Extra clauses, negations,
conditions, punctuation, unrecognized numbers, an expired window, STOP,
a replaced task, a disabled sink, or a restarted process cannot fill it.
The original `TaskContext` holds the single task, its revision and both
turn IDs. ASR output is only a hypothesis; USER_TURN labels provenance,
not owner identity or permission.

When the Lab build flag AND the UI shadow sink are enabled, a supported
volume turn and near-misses with unsupported modifiers/conditions are quarantined **before** LocalCommandRouter,
authentication, Android dispatch, and cloud planning. The voice task ledger
records BLOCKED, and recognition is rearmed without a success claim.
This remains true if the optional meaning computation fails, or the sink is
enabled at either gate read around observation. With shadow OFF, stable routing is unchanged.
Unrelated phrases continue through the existing guarded route. No Android action,
cloud call, background capture, storage, TTS clarification prompt, or
unaddressed follow-up is introduced by the adapter. The existing routing
can still execute a separately authorized command, independent of this
shadow result. The second utterance must pass the normal wake gate.

Host test: `bash scripts/test_voice_clarification_shadow_jvm.sh`.
The host uses Android stubs; it cannot prove Android compilation,
microphone behavior or Samsung A52 functionality. A full Android Lab
build and real-device verification remain mandatory before any merge.
GitHub Actions must not be run.
