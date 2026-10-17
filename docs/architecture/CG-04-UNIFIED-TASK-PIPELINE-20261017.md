# CG-04/1: bounded task pipeline over existing Android routes

Status: isolated Lab feature, not merged into the working installed APK. This does NOT finish CG-03 trusted observation integration or activate CognitiveStepHandoff, CELL, NeuroVoice or new tools.

## Verified code path and minimal change

Existing UI and always-on foreground voice both enter `AgentRuntime.matchLocal()`, `executeLocal()`, `plan()` and `confirm()`. A fast local command already bypasses the OpenAI planner; a complex request enters the existing `AgentOrchestrator.run()`. Actual Android actions remain exclusively behind `ActionEngine.execute()` and Lab `AndroidOperationAuthority`, with OwnerGate and operation-bound confirmation checks. Existing `CompletionVerifier` and `TaskEvidenceLedger` remain the evidence owners. Do not create a second ActionEngine, memory-based permissions, or planner-provided native approval.

Added `TaskFlowCoordinator` as a bounded stateless JVM coordinator. Each **single existing invocation** passes `ROUTED -> PREFLIGHT -> DISPATCH -> EVIDENCE -> RESPONSE` or stops before dispatch. It rechecks the original cancellation epoch and caller activity before preflight, before dispatch, after dispatch and after verification. A rejected preflight dispatches nothing. Once native dispatch has happened it never retries even if a later STOP arrives, and it reports that a side effect may already have occurred. It never stores transcripts, device snapshots, permissions or approval tokens. It calls the **same** existing function for Android native dispatch; its preflight is extra deny-only filtering, NOT permission.

`AgentRuntime` uses this coordinator only when `BuildConfig.APPLICATION_ID` ends with `.lab` (stable unchanged). It wraps all three existing entry points: LOCAL, PLANNER, CONFIRMED_ACTION. The PLANNER route can still return text without device authorization, while any Android operation in the existing planner must pass the native authority layer. Cloud replies always map to `UNVERIFIED`; pending confirmation stays pending. Only the existing typed CompletionVerifier can report `CONFIRMED_BY_EXISTING_VERIFIER`. The two live callers (MainActivity and VoiceForegroundService) still own `AgentExecutionGate`, `TaskEvidenceLedger`, STOP, and owner session lifecycle.

**Important:** this is a wiring and lifecycle improvement, not a new generative AI. The CG-01/02 symbolic planner and CG-03 device observation remain isolated/inactive. This pipeline does not sequence *individual actions inside* AgentOrchestrator's multi-round cloud loop, nor make all modules a self-running neural organism. It does not claim lower latency or battery use until actual A52 measurements.

## Evidence

`bash scripts/test_task_flow_coordinator_jvm.sh` verifies the actual new pure Kotlin coordinator: preflight deny and confirm wait, epoch STOP before and during dispatch, lost verification, five-stage order, no retry after an exception, no false upgrade from unverified reply.

`bash scripts/test_agent_runtime_task_flow_host.sh` compiles the **actual modified AgentRuntime.kt**, actual Action.kt and coordinator against explicit JVM stubs for Android-facing dependencies, and exercises Lab local route/owner denial/STOP, confirm, cloud pending/STOP and stable variant untouched. Stubs are NOT Android permission tests or device evidence.

Android Gradle assembleLab, lintLab, real SDK/ADB, owner-bound signing compatibility, actual APK and Samsung A52 tests are separate mandatory gates. If unavailable, mark BLOCKED rather than declaring a build. The local native VAD model and hearing, CELL and existing stable branch are unchanged.

## Next required integration

1. Android build/compile this branch and run instrumentation smoke, owner/permission/camera confirmation and STOP tests, sign with approved Lab identity.
2. Implement authenticated Android observations and strictly operation-bound action receipts before **any** live CG-03 goal-engine execution. Preserve one native executor.
3. After a verified build, compare wake-only, simple local and multi-step cloud latency/battery on the A52 against the previous installed Lab. Roll back if evidence, wake or safety regresses.

### Additional verification hardening

The real repository `CompletionVerifier.kt` and `LocalActionEvidence.kt` are now compiled by `test_agent_runtime_task_flow_host.sh` instead of a fake CompletionVerifier object. A newly added negative test confirms that `Action.Back` with a superficially successful `Result` returns `RETURNED_UNVERIFIED` and the explicit unverified user reply. Only a whitelisted `SetFlashlight` readback-shaped result can become `STATE_CONFIRMED`. Android APIs, OwnerGate, and AgentOrchestrator are still host stubs. The updated runtime host assertion count is 26, and pure coordinator assertions remain 28.

### Release safety / explicit Lab build gate

The integration is behind `BuildConfig.TASK_FLOW_ENABLED`, set FALSE in defaultConfig and ALL stable variants. Only a Lab build may enable it by supplying explicit `JARVIS_LAB_TASK_FLOW_ENABLED=true` as a trusted Gradle property/environment setting for a controlled signed test build. Invalid values are rejected; when absent it remains FALSE. Normal installed Lab therefore retains existing routing until a separate trial is requested. A host stub sets the flag true to exercise 28+28 pipeline checks; it also tests the flag-off native path. The compile-time gate is not a permission, OwnerGate and AndroidOperationAuthority still decide actions.
