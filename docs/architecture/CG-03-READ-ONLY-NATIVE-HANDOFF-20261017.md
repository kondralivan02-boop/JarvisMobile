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

## Independent provenance-boundary verification (2026-10-23)

Reviewed branch `test/lab-cognitive-provenance-boundary-20261023`, starting at
`dcafeb41b96c3c0317501f3cd7977239f18668c7`, with a clean worktree.

The existing registry/world list snapshots were retained. A new deterministic
regression initially failed: a caller-owned capability `mutatesKeys` set could
lose a forbidden key during observation capture, changing a rejected symbolic
plan into a candidate. The handoff now snapshots all three capability sets and
both goal sets before reading the caller's worlds. Constructors revalidate the
copies. Concurrent/invalid copies fail closed; in particular, a world list that
grew beyond its original 64-observation bound returns `WORLD_CHANGED` rather than
letting an IllegalArgumentException escape. These checks do not authenticate
provenance or create an atomic Android observation/dispatch transaction.

The normal `test_cognitive_step_handoff_jvm.sh` runner previously omitted
`CognitiveProvenanceBoundaryTest.kt`. It now compiles both test entrypoints once
with the real Action.kt and runs each explicitly. The provenance test covers
memory and synthetic labels, forged device labels, STOP and unverified
already-observed goals. An unrelated compile error in the linked volume host
test (`Long == Int`) was corrected with the `81L` literal; native source is unchanged.

Executed on JDK 17 / Kotlin 2.2.10:

| Command | Actual JVM result |
| --- | --- |
| `bash scripts/test_cognitive_step_handoff_jvm.sh` | 30 handoff + 7 provenance checks PASS |
| `bash scripts/test_cognitive_goal_core_jvm.sh` | 31 assertions PASS |
| `bash scripts/test_cognitive_fake_world_jvm.sh` | 49 fake-world + 5 safety + 15 epoch checks PASS |
| `bash scripts/test_cognitive_core_runtime_contract_jvm.sh` | PASS, dispatch count 0 |
| `bash scripts/test_cognitive_isolated_cycle_jvm.sh` | 33 scenarios PASS, deterministic |
| `bash scripts/test_cognitive_android_volume_jvm.sh` | 51 host assertions PASS |
| `bash scripts/test_cognitive_android_torch_jvm.sh` | 33 host assertions PASS |
| `bash -n scripts/test_cognitive_step_handoff_jvm.sh` | PASS |
| `git diff --check` | PASS |

Source inspection found no Handoff caller in `app/src/main`, no executor
dependency in Handoff, and no native dispatch from its Lab consumers. Android
observer tests above use host fixtures, not Android services. The fake-world
suite dispatches only through its synthetic test port. The runtime-contract
compiler emits an existing warning about an always-null executableCommand check.

`DEVICE_ADAPTER` is still forgeable metadata: inspectReadOnly may return a
RequiresNativeGate *proposal* with all three authority/confirmation/effect flags
false. runtimeEntry remains Disabled and LIVE_INTEGRATION_ENABLED remains false.
This is not a provenance attestation fix or permission to enable live integration.
Future consumers must independently authenticate/recapture native state and
recheck OwnerGate, operation tickets, current cancellation and native readback.
Returned proposals can become stale; copying input collections is not a durable
lease or a defense against malicious code already executing inside the app.

No Android APK, Gradle Android build, device test or installation was performed
for this pure-Kotlin change. CELL-07, OwnerGate and production executor sources
were not modified. No GitHub Actions or merge was used.
