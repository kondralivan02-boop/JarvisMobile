package io.jarvis.mobile.agent.runtime.cognitive

/** Lab-only read-only world bounds; does not sample Android or dispatch actions. */
fun main() {
    val shadow = TaskContinuityBridge.ShadowRef(11, 4, 12, 1,
        TaskContinuityBridge.MeaningOrigin.USER_TURN)
    val cognitive = TaskContinuityBridge.CognitiveRef(7000, 901, 3, 12, 5)
    val continuity = TaskContinuityBridge.inspect(TaskContinuityBridge.Input(
        shadow, cognitive, 12, 3, 4, 1,
        TaskContinuityBridge.ResultRef(null, null, false), true
    )) as TaskContinuityBridge.Verdict.Continuity
    val live = CognitiveVolumeMeaningPort.LiveState(true, 12, 3, 4, 1)
    val meaning = CognitiveVolumeMeaningPort.MeaningFields(
        1, emptyList(), emptySet(), emptyList(), emptySet())
    fun inspect(maximum: String, index: String = "6",
                source: GoalReasoningCore.Source = GoalReasoningCore.Source.DEVICE_ADAPTER,
                state: CognitiveVolumeMeaningPort.LiveState = live): CognitiveVolumeMeaningPort.Verdict {
        val world = GoalReasoningCore.World(5, listOf(
            GoalReasoningCore.Observation(
                GoalReasoningCore.Fact("audio.media.volume.index", index), 10_000, source),
            GoalReasoningCore.Observation(
                GoalReasoningCore.Fact("audio.media.volume.max", maximum), 10_000, source)))
        return CognitiveVolumeMeaningPort.inspect(CognitiveVolumeMeaningPort.Input(
            continuity, meaning, world, 10_000, state))
    }
    val invalid = CognitiveVolumeMeaningPort.Verdict.Rejected(
        CognitiveVolumeMeaningPort.Rejection.INVALID_VOLUME_WORLD)
    var checks = 0
    fun verify(ok: Boolean, label: String) { check(ok) { label }; checks++ }
    verify(inspect("15") is CognitiveVolumeMeaningPort.Verdict.Candidate,
        "ordinary bounded volume accepted")
    verify(inspect("100", "100") is CognitiveVolumeMeaningPort.Verdict.Candidate,
        "maximum 100 accepted")
    verify(inspect("1", "1") is CognitiveVolumeMeaningPort.Verdict.Candidate,
        "minimum 1 accepted")
    verify(inspect("101") == invalid, "maximum 101 rejected")
    verify(inspect(Int.MAX_VALUE.toString()) == invalid, "huge maximum rejected")
    verify(inspect("0") == invalid, "zero maximum rejected")
    verify(inspect("15", "16") == invalid, "index beyond maximum rejected")
    verify(inspect("15", source = GoalReasoningCore.Source.MEMORY_OR_MODEL) ==
        CognitiveVolumeMeaningPort.Verdict.Rejected(
            CognitiveVolumeMeaningPort.Rejection.STALE_OR_UNTRUSTED_WORLD),
        "model or memory cannot attest device state")
    verify(inspect("101", state = live.copy(cancellationEpoch = 13)) ==
        CognitiveVolumeMeaningPort.Verdict.Rejected(
            CognitiveVolumeMeaningPort.Rejection.STALE_TASK),
        "STOP precedence preserved")
    println("STAGE_C_VOLUME_WORLD_BOUND: PASS checks=$checks android=NOT_RUN")
}
