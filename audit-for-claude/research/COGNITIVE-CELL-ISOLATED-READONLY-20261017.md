# CG/CELL: isolated lab-only read inspection, disabled by default

Date: 2026-10-17. Base Lab source: `730000f0aad85d3c5062e679a04251d41528e645`.
This is a **research-only branch**. No voice, planner, UI, cloud, owner permissions or production connection.

## Grounding and audit corrections

Claude's supplied independent audit recommends a default-OFF, read-only CELL/Cognitive experiment. Source confirms CELL and Cognitive Core are separate and `CognitiveStepHandoff.LIVE_INTEGRATION_ENABLED=false`.

The audit's *priority 1* (`listenNow/scheduleListen` silent guard) **already has a separate source change** on `diagnostics/lab-live-microphone-20261017` (`LISTEN_DEFERRED` reasons). That diagnostic is **not part of installed 730000f** and no installed APK is claimed here. Do not duplicate or merge it into this memory experiment.

Correction: `CellSettings.attach` calls `LabCellMemory.get` and `store.enabled()`; `store.enable()/disable()` currently only switch the in-memory generation guard. The audited claim that the ON/OFF switch necessarily performs synchronous encrypted file I/O and Keystore operations is **not supported by the inspected implementation**. Future `queryNow/propose/confirm` operations do perform disk and crypto work and must stay off the main thread.

## Change

- `CognitiveCellBridge.runtimeEntry` is hard OFF and does not evaluate a supplied bridge factory, even if memory is enabled. It returns only `Disabled`.
- `CognitiveCellAndroidInspection` is Lab-only, not called by application runtime. A manual research caller could read through `LabCellMemory.get(applicationContext).bridge`, which is the existing `ControlledMemoryBridge` boundary.
- Research inspection runs on a dedicated daemon worker, not the UI/audio thread. Asynchronous suspended results are marshalled back onto that worker. Provider failures fail closed as `MemoryResult.Unavailable`.
- Actual policy, confirmed-only filtering and epoch validation are the existing `ControlledMemoryBridge` / `CellStore` responsibilities; this experiment does not create permissions or bypass them.
- Nothing in the live `VoiceForegroundService`, `AgentRuntime`, `AgentOrchestrator`, `MainActivity` or cloud path invokes the new bridge. No context is published or sent to OpenAI.

## Verification limits and next gates

- `bash scripts/test_cognitive_cell_bridge_jvm.sh` checks 12 real JVM assertions using the actual `MemoryModels.kt` and `MemoryBridgeContract.kt` from the pinned source: default OFF without invoking provider, dedicated worker, failure fail-closed, suspended result.
- `python3 scripts/validate_cognitive_cell_gate.py` checks source isolation. Source checks are not an Android compile.
- Existing `scripts/test_cell_lab_integration.sh` is unchanged.
- **Android BUILD NOT RUN / DEVICE TEST NOT RUN** in this documentation/coding session. The Android SDK and Samsung/ADB connection are unavailable.
- A manual runtime test enabling any bridge remains **NO-GO** until Android instrumentation verifies memory ON/OFF, AndroidKeystore, force-stop restoration, lifecycle generation and UI frame time. Do not change `LIVE_INTEGRATION_ENABLED` before a separate review, privacy policy and device evidence.
