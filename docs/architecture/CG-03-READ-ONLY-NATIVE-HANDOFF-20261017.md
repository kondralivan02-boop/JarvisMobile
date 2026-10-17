# CG-03/1: Typed read-only handoff, OFF by default

Base: 54aab723c713b5a171038cad8476f42dbb091efe. Scope: isolated Lab research only. This is the first preparatory slice of CG-03, NOT native Android integration.

## Inspected existing runtime

The shared AgentRuntime routes through AgentOrchestrator and the existing ActionEngine. In Lab, ActionEngine.execute delegates to AndroidOperationAuthority before private native dispatch. LocalActionEvidence/CompletionVerifier do not treat generic successful dispatch as independently verified state. This path remains unchanged. Only Android's existing typed Action sealed interface is reused in the new host-tested contract.

## Implemented contract

CognitiveStepHandoff is under app/src/lab/java and is not called by AgentRuntime. LIVE_INTEGRATION_ENABLED is a compile-time false; runtimeEntry always returns Disabled. No action executor, Android permission, user confirmation, operation ticket, native lease, runtime hook, CELL hook or model-driven enabling was added.

inspectReadOnly takes caller-supplied task, cancellation generations, goal, two observation snapshots and capability-to-Action bindings. It checks task/epoch consistency, bounded unique bindings, contradictory observations, age and untrusted model-only observations, same-epoch rewrites, rollback, and changed generations. It independently asks GoalReasoningCore for a candidate, disallows forbidden mutations and maps only the FIRST plan step to an existing typed Action.

The candidate is named RequiresNativeGate. It explicitly reports authorityGranted=false, nativeConfirmationSatisfied=false, deviceEffectVerified=false; plannerRequestsOwnerConfirmation is merely metadata. An already-observed goal yields UnverifiedAlreadyObserved, not real-world success. No approval for a multi-step Android operation is possible here.

## Verification

Run these three host scripts:

    bash scripts/test_cognitive_goal_core_jvm.sh
    bash scripts/test_cognitive_fake_world_jvm.sh
    bash scripts/test_cognitive_step_handoff_jvm.sh

Executed: 28 CG-01, 49 CG-02, 5 CG-02 safety, 15 epoch consistency and 23 CG-03 checks: 120 Kotlin/JVM PASS. The CG-03 runner compiles the exact repository Action.kt, not a test-only substitute. Bash syntax and staged Git whitespace checks also pass. No Gradle/SDK/ADB/assembleLab/device test/APK exists in this environment.

## Trust limits, blockers for completing CG-03

Device-labelled observations, epochs, capability mappings and cancellation values here remain caller-supplied; they can be spoofed. Nothing in the read-only inspection can authorize an action or confirm its result. A malicious provider can forge a later epoch and false facts. A plan's predicted effects are never independent receipts.

To finish CG-03, implement a trusted native Android observation source with monotonic revisions and lifecycle-aware cancellation; validate complete native action arguments/target/owner/permissions at dispatch under the existing AndroidOperationAuthority and ConfirmationTicketGate, including sensitive UI/camera. Bind real execution receipts to the exact operation and perform independent readback. Run Gradle Lab build and Galaxy A52 integration checks before separately reviewing any feature-flag enablement. Keep ActionEngine the ONLY native executor.

Known unrelated findings still open: LabHearingBackend frame-size handling and LabCellMemory documentation/erase behavior. Stable Lab, CELL, NeuroVoice and production branches are not modified by this isolated feature commit.
