package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.agent.Action

/**
 * Security characterization for the CG-03 trust boundary.
 *
 * A source enum is caller-supplied metadata, NOT authenticated Android evidence.
 * This executable test deliberately demonstrates the current limitation.
 * Never wire inspectReadOnly() directly to untrusted model/CELL output.
 */
fun main() {
    val current = GoalReasoningCore.Fact("ui.screen", "home")
    val desired = GoalReasoningCore.Fact("ui.screen", "settings")
    val capability = GoalReasoningCore.Capability(
        id = "ui.open_settings",
        requires = setOf(current),
        predicts = setOf(desired),
        mutatesKeys = setOf("ui.screen")
    )
    // These observations are constructed by this test, not by Android.
    val spoofed = GoalReasoningCore.World(41, listOf(
        GoalReasoningCore.Observation(current, 1_000, GoalReasoningCore.Source.DEVICE_ADAPTER)
    ))
    val memory = GoalReasoningCore.World(42, listOf(
        GoalReasoningCore.Observation(current, 1_000, GoalReasoningCore.Source.MEMORY_OR_MODEL)
    ))
    fun inspect(world: GoalReasoningCore.World) = CognitiveStepHandoff.inspectReadOnly(
        CognitiveStepHandoff.Inspection(
            taskId = 9,
            expectedCancellationEpoch = 7,
            observedCancellationEpoch = 7,
            goal = GoalReasoningCore.Goal(setOf(desired)),
            planningWorld = world,
            handoffWorld = world,
            bindings = listOf(CognitiveStepHandoff.Binding(capability, Action.InternetSettings)),
            nowMs = 1_100
        )
    )

    check(inspect(memory) == CognitiveStepHandoff.Verdict.Rejected(CognitiveStepHandoff.Rejection.STALE_OR_UNTRUSTED_OBSERVATION)) {
        "Memory-labelled observations must not establish device state"
    }

    // Known trust-boundary gap: a forged DEVICE_ADAPTER label passes symbolic checks.
    // The verdict remains a proposal only; it MUST NOT be treated as permission.
    val forged = inspect(spoofed)
    check(forged is CognitiveStepHandoff.Verdict.RequiresNativeGate) {
        "Characterization changed: reassess provenance authentication and update this test"
    }
    check(forged.action == Action.InternetSettings &&
        !forged.authorityGranted &&
        !forged.nativeConfirmationSatisfied &&
        !forged.deviceEffectVerified) {
        "A symbolic candidate must never grant execution authority or verified effects"
    }
    check(!CognitiveStepHandoff.LIVE_INTEGRATION_ENABLED && CognitiveStepHandoff.runtimeEntry() == CognitiveStepHandoff.Verdict.Disabled) {
        "Unauthenticated symbolic observations must not reach production dispatch"
    }

    println("COGNITIVE PROVENANCE BOUNDARY: PASS; spoofed_label=PROPOSAL_ONLY; dispatches=0")
}
