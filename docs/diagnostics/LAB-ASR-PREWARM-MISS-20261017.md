# Lab ASR prewarm cache-miss evidence (2026-10-17)

**Scope:** passive diagnostics only, Lab voice path on `730000f`. No behavior change to loading, cache TTL, audio capture, provider, permissions or OwnerGate. This branch starts from the exact APK source commit and is **NOT Android-build/device-verified**.

## Reason

Owner-supplied runtime self-test at 2026-10-17 16:57:44: `tap_to_listening_ms=5813`, `vad_ready_ms=1391`, `asr_ready_ms=5590`, `first_pcm_ms=5813`. The report does not contain `prewarm_reused_ms` or `prewarm_waited_ms`.

Source verification: `HearingBackendWarmup.takeOrCreate()` previously returned `factory()` on empty idle slot without marking any prewarm stage. The cache holds one idle decoder for at most 20 s. Activity's `onResume()` triggers opt-in prewarm only if permission, session/OwnerGate, and voice inactivity checks pass; the source does not guarantee prewarm is active at the later user tap. Absence of reuse/wait in the old report is **consistent with an unrecorded cache miss**, not proof of its exact reason.

## Minimal instrumentation

- New passive `VoiceStartupTrace.Stage.PREWARM_MISS` on actual cache miss, recorded **before** cold decoder allocation on HearingEngine's worker.
- Existing `PREWARM_REUSED` and `PREWARM_WAITED` retained; no new threads, model allocations, logs, network requests or persistent storage.
- The miss does not say **why** no idle decoder was present (expired, not requested, already claimed, etc.).
- Kotlin signature retains trailing-lambda compatibility: `onWarmupUsed` remains the last lambda parameter. Test first revealed the incompatibility when `onCacheMiss` was appended after it; signature corrected before commit.

## Evidence levels

- Source: expected wiring reviewed at pinned `730000f`.
- Host JVM: prewarm cache hit/miss and callback order, pending claims, ownership and cancellation; VoiceStartupTrace monotonic stage/clear.
- Source validator: dedicated `validate_voice_startup.py` assertions for miss wiring.
- Android BUILD: NOT RUN by this change.
- Device timing: NOT RUN for this change. The original 5.8 s screenshot/report is not a post-change comparison.

## Device follow-up

Keep `JarvisAccessibilityService` enabled and OwnerGate `AUTHORIZED`. In future APK containing this change, collect **five cold starts** (force-stop between each; reopen app manually) and **five warm starts** (stay in app, stop/restart voice within an active session). Record startup stages and `prewarm_miss_ms` / `prewarm_waited_ms` / `prewarm_reused_ms` when present, without transcripts or audio. Do not infer speedup or change decoder retention until an actual warm/cold dataset shows it is warranted.
