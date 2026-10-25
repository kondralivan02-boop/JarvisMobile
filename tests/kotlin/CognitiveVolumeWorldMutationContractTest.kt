package io.jarvis.mobile.agent.runtime.cognitive

import java.util.ConcurrentModificationException

/** Lab-only mutable World input contract; no Android sampling or action execution. */
fun main() {
    val volumeIndex = GoalReasoningCore.Observation(
        GoalReasoningCore.Fact("audio.media.volume.index", "6"), 10_000L,
        GoalReasoningCore.Source.DEVICE_ADAPTER)
    val maximum = GoalReasoningCore.Observation(
        GoalReasoningCore.Fact("audio.media.volume.max", "15"), 10_000L,
        GoalReasoningCore.Source.DEVICE_ADAPTER)
    val irrelevant = GoalReasoningCore.Observation(
        GoalReasoningCore.Fact("unrelated.sensor", "ok"), 10_000L,
        GoalReasoningCore.Source.DEVICE_ADAPTER)
    val shadow = TaskContinuityBridge.ShadowRef(101, 4, 12, 1,
        TaskContinuityBridge.MeaningOrigin.USER_TURN)
    val cognitive = TaskContinuityBridge.CognitiveRef(7000, 901, 3, 12, 9)
    val continuity = TaskContinuityBridge.inspect(TaskContinuityBridge.Input(
        shadow, cognitive, 12, 3, 4, 1,
        TaskContinuityBridge.ResultRef(null, null, false), true
    )) as TaskContinuityBridge.Verdict.Continuity
    val live = CognitiveVolumeMeaningPort.LiveState(true, 12, 3, 4, 1)
    val meaning = CognitiveVolumeMeaningPort.MeaningFields(
        1, emptyList(), emptySet(), emptyList(), emptySet())
    fun inspect(world: GoalReasoningCore.World,
                state: CognitiveVolumeMeaningPort.LiveState = live) =
        CognitiveVolumeMeaningPort.inspect(CognitiveVolumeMeaningPort.Input(
            continuity, meaning, world, 10_000L, state))
    val stale = CognitiveVolumeMeaningPort.Verdict.Rejected(
        CognitiveVolumeMeaningPort.Rejection.STALE_OR_UNTRUSTED_WORLD)
    var checks = 0
    fun verify(ok: Boolean, name: String) { check(ok) { name }; checks++ }

    verify(inspect(GoalReasoningCore.World(9, listOf(volumeIndex, maximum))) is
        CognitiveVolumeMeaningPort.Verdict.Candidate, "normal candidate preserved")
    verify(inspect(GoalReasoningCore.World(9,
        listOf(volumeIndex, maximum) + List(62) { irrelevant })) is
        CognitiveVolumeMeaningPort.Verdict.Candidate, "64 observations accepted")
    val mutable = mutableListOf(volumeIndex, maximum)
    val world = GoalReasoningCore.World(9, mutable)
    mutable.addAll(List(63) { irrelevant })
    verify(inspect(world) == stale, "65 observations added after World.init rejected")

    class Expanding : AbstractList<GoalReasoningCore.Observation>() {
        var expanded = false
        var reads = 0
        override val size: Int get() = if (expanded) 5000 else 2
        override fun get(index: Int): GoalReasoningCore.Observation {
            reads++
            return when (index) { 0 -> volumeIndex; 1 -> maximum; else -> irrelevant }
        }
    }
    val expanding = Expanding()
    val huge = GoalReasoningCore.World(9, expanding)
    expanding.expanded = true
    verify(inspect(huge) == stale, "5000-item post-construction World rejected")
    verify(expanding.reads <= 64, "at most 64 observation reads, got ${expanding.reads}")

    class GrowingOnRead : AbstractList<GoalReasoningCore.Observation>() {
        var grown = false
        override val size: Int get() = if (grown) 65 else 2
        override fun get(index: Int): GoalReasoningCore.Observation {
            if (index == 0) grown = true
            return when (index) { 0 -> volumeIndex; 1 -> maximum; else -> irrelevant }
        }
    }
    val growing = GrowingOnRead()
    val duringRead = GoalReasoningCore.World(9, growing)
    verify(inspect(duringRead) == stale, "list growth during bounded copy rejected")

    class Throwing : AbstractList<GoalReasoningCore.Observation>() {
        var expanded = false
        override val size: Int get() = if (expanded) 3 else 2
        override fun get(index: Int): GoalReasoningCore.Observation = when (index) {
            0 -> volumeIndex
            1 -> maximum
            else -> throw ConcurrentModificationException("mutated during read")
        }
    }
    val throwing = Throwing()
    val torn = GoalReasoningCore.World(9, throwing)
    throwing.expanded = true
    verify(inspect(torn) == stale, "concurrent list failure rejected, not propagated")
    verify(inspect(world, live.copy(cancellationEpoch = 13)) ==
        CognitiveVolumeMeaningPort.Verdict.Rejected(CognitiveVolumeMeaningPort.Rejection.STALE_TASK),
        "STOP precedence retained")
    verify(runCatching { GoalReasoningCore.World(9,
        listOf(volumeIndex, maximum) + List(63) { irrelevant }) }.isFailure,
        "World.init still rejects 65 direct observations")
    println("STAGE_C_VOLUME_WORLD_MUTATION: PASS checks=$checks android=NOT_RUN")
}
