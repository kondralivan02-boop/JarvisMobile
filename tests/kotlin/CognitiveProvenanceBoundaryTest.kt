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
    val core = GoalReasoningCore
    val gate = CognitiveStepHandoff
    val current = core.Fact("ui.screen", "home")
    val desired = core.Fact("ui.screen", "settings")
    val capability = core.Capability(
        id = "ui.open_settings",
        requires = setOf(current),
        predicts = setOf(desired),
        mutatesKeys = setOf("ui.screen")
    )
    // These observations are constructed by this test, not by Android.
    val spoofed = core.World(41, listOf(
        core.Observation(current, 1_000, core.Source.DEVICE_ADAPTER)
    ))
    val memory = core.World(42, listOf(
        core.Observation(current, 1_000, core.Source.MEMORY_OR_MODEL)
    ))
    fun inspect(world: GoalReasoningCore.World) = gate.inspectReadOnly(
        gate.Inspection(
            taskId = 9,
            expectedCancellationEpoch = 7,
            observedCancellationEpoch = 7,
            goal = core.Goal(setOf(desired)),
            planningWorld = world,
            handoffWorld = world,
            bindings = listOf(gate.Binding(capability, Action.InternetSettings)),
            nowMs = 1_100
        )
    )

    check(inspect(memory) == gate.Verdict.Rejected(gate.Rejection.STALE_OR_UNTRUSTED_OBSERVATION)) {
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
    check(!gate.LIVE_INTEGRATION_ENABLED && gate.runtimeEntry() == gate.Verdict.Disabled) {
        "Unauthenticated symbolic observations must not reach production dispatch"
    }

    println("COGNITIVE PROVENANCE BOUNDARY: PASS; spoofed_label=PROPOSAL_ONLY; dispatches=0")
}
