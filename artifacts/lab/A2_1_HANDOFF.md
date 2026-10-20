# A2.1 Handoff — Cognitive Shadow isolation hardening

**Branch:** `fix/lab-cognitive-shadow-a2-hardening-20261020`  
**HEAD:** `5c4fdfe9c58334ae3c60131a8925948784907697`  
**Parent (A2):** `86bd2dcff69bd6fa2661bdfb842e901e7c9046ce`  
**PR:** none (owner: do not open)

## STATUS

| Gate | Result |
|------|--------|
| COMMITTED | YES |
| TESTED | YES (JVM shadow + full regress) |
| ANDROID COMPILE | YES (`compileDiagnosticsLabKotlin`, `compileLabKotlin`) |
| BUILT APK | NO |
| DEVICE VERIFIED | NO |

## Changes (lab + tests only)

1. **R1** — `CognitiveShadowDiagAdapter` instance race latches; `runAuto` never touches singleton `CognitiveShadowLabAdapter` hooks.
2. **R2** — removed `AgentRuntime.matchLocal(..., observeShadow=true)` from `runAuto`; router check is JVM-only.
3. **Provenance** — diagnostic Seen uses `SYNTHETIC_DIAGNOSTIC` (no production `worldProvenance()`).
4. **R3** — production snapshot includes stats + `lastObservation`; concurrent user observe → INCONCLUSIVE stats drift; JVM attribution via independent `userHits`.
5. **R4** — `prepareExistingVolumeMeaning` / `cleanupPreparedTask` moved to `tests/fixtures/cognitive-shadow/.../CognitiveShadowJvmFixtures.kt`.
6. **Singletons** — `runAuto` uses local `MockShadowSession`; does not `reset()` shared `MockShadowActionConsumer`.

## Residual risk

`TaskOwnershipContract` remains process-wide: concurrent production+diag observes that both call `CognitiveShadowDiagAdapter` / `runOwnedVolumeDemo` can supersede ownership mid-reasoning. Concurrent attribution probe uses a noop counting adapter to avoid that cross-talk.
