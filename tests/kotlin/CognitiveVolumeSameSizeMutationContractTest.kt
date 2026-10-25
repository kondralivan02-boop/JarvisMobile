package io.jarvis.mobile.agent.runtime.cognitive

/** Host-only adversarial List. A device source label is NOT Android attestation. */
fun main() {
    fun obs(key: String, value: String) = GoalReasoningCore.Observation(
        GoalReasoningCore.Fact(key, value), 10_000L, GoalReasoningCore.Source.DEVICE_ADAPTER)
    val index = obs("audio.media.volume.index", "6")
    val altered = obs("audio.media.volume.index", "12")
    val maximum = obs("audio.media.volume.max", "15")
    val shadow = TaskContinuityBridge.ShadowRef(101, 4, 12, 1,
        TaskContinuityBridge.MeaningOrigin.USER_TURN)
    val cognitive = TaskContinuityBridge.CognitiveRef(7000, 901, 3, 12, 9)
    val continuity = TaskContinuityBridge.inspect(TaskContinuityBridge.Input(
        shadow, cognitive, 12, 3, 4, 1,
        TaskContinuityBridge.ResultRef(null, null, false), true
    )) as TaskContinuityBridge.Verdict.Continuity
    val meaning = CognitiveVolumeMeaningPort.MeaningFields(1, emptyList(), emptySet(), emptyList(), emptySet())
    val live = CognitiveVolumeMeaningPort.LiveState(true, 12, 3, 4, 1)
    fun inspect(world: GoalReasoningCore.World) = CognitiveVolumeMeaningPort.inspect(
        CognitiveVolumeMeaningPort.Input(continuity, meaning, world, 10_000L, live))
    var checks = 0
    fun verify(ok: Boolean, label: String) { check(ok) { label }; checks++ }
    verify(inspect(GoalReasoningCore.World(9, listOf(index, maximum))) is
        CognitiveVolumeMeaningPort.Verdict.Candidate, "stable two-element world")

    class SameSizeChange : AbstractList<GoalReasoningCore.Observation>() {
        private val backing = mutableListOf(index, maximum)
        var reads = 0
        override val size: Int get() = backing.size
        override fun get(index: Int): GoalReasoningCore.Observation {
            reads++
            val value = backing[index]
            if (index == 1 && reads == 2) backing[0] = altered
            return value
        }
    }
    val changing = SameSizeChange()
    val world = GoalReasoningCore.World(9, changing)
    val verdict = inspect(world)
    verify(verdict == CognitiveVolumeMeaningPort.Verdict.Rejected(
        CognitiveVolumeMeaningPort.Rejection.STALE_OR_UNTRUSTED_WORLD),
        "same-size mutation during snapshot must fail closed, got $verdict")
    verify(changing.reads <= 128, "bounded two-pass read count")

    class MaximumChanges : AbstractList<GoalReasoningCore.Observation>() {
        private val backing = mutableListOf(index, maximum)
        override val size: Int get() = backing.size
        var reads = 0
        override fun get(index: Int): GoalReasoningCore.Observation {
            reads++
            val value = backing[index]
            if (index == 1 && reads == 2)
                backing[1] = obs("audio.media.volume.max", "7")
            return value
        }
    }
    verify(inspect(GoalReasoningCore.World(9, MaximumChanges())) ==
        CognitiveVolumeMeaningPort.Verdict.Rejected(
            CognitiveVolumeMeaningPort.Rejection.STALE_OR_UNTRUSTED_WORLD),
        "same-size maximum replacement must fail closed")

    val unrelated = obs("unrelated.sensor", "ok")
    val stable64 = GoalReasoningCore.World(9, listOf(index, maximum) + List(62) { unrelated })
    verify(inspect(stable64) is CognitiveVolumeMeaningPort.Verdict.Candidate,
        "stable 64-observation world accepted")
    val mutable = mutableListOf(index, maximum)
    val oversized = GoalReasoningCore.World(9, mutable)
    mutable.addAll(List(63) { unrelated })
    verify(inspect(oversized) == CognitiveVolumeMeaningPort.Verdict.Rejected(
        CognitiveVolumeMeaningPort.Rejection.STALE_OR_UNTRUSTED_WORLD),
        "post-init growth to 65 rejected")
    verify(!CognitiveVolumeMeaningPort.LIVE_INTEGRATION_ENABLED &&
        CognitiveVolumeMeaningPort.runtimeEntry() == CognitiveVolumeMeaningPort.Verdict.Disabled,
        "live routing stays disabled")
    println("STAGE_C_VOLUME_SAME_SIZE_MUTATION: PASS checks=$checks android=NOT_RUN")
}
