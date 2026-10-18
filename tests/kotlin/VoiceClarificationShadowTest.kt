package io.jarvis.mobile.voice

import io.jarvis.mobile.BuildConfig
import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.runtime.LocalBrainShadowObserver
import io.jarvis.mobile.agent.runtime.TaskContext

/** Real AgentRuntime and TaskContext; Android dependencies are host stubs. */
fun main() {
    var checks = 0
    fun verify(value: Boolean, label: String) { check(value) { label }; checks++ }
    fun observe(text: String, id: String, at: Long) =
        VoiceClarificationShadow.observeAccepted(text, id, at)

    BuildConfig.APPLICATION_ID = "io.jarvis.mobile.lab"
    BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED = true
    AgentCommandCancellation.epoch = 7
    VoiceClarificationShadow.reset()
    verify(!VoiceClarificationShadow.shouldQuarantine("убавь громкость"), "sink OFF does not change routing")
    verify(observe("убавь громкость", "v1", 1_000) == null, "OFF without installed sink")
    verify(TaskContext.current() == null, "OFF allocates no task")
    LocalBrainShadowObserver.install(LocalBrainShadowObserver.Sink { _, _, _ -> })
    BuildConfig.APPLICATION_ID = "io.jarvis.mobile"
    verify(!VoiceClarificationShadow.shouldQuarantine("убавь громкость"), "stable build never quarantines")
    verify(observe("убавь громкость", "v2", 1_000) == null, "stable build blocked")
    BuildConfig.APPLICATION_ID = "io.jarvis.mobile.lab"
    BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED = false
    verify(!VoiceClarificationShadow.shouldQuarantine("убавь громкость"), "build flag OFF never quarantines")
    verify(observe("убавь громкость", "v3", 1_000) == null, "build flag OFF")
    BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED = true
    verify(VoiceClarificationShadow.shouldQuarantine("Убавь громкость"), "first turn quarantined")
    verify(VoiceClarificationShadow.shouldQuarantine("на два деления"), "second turn quarantined")
    verify(VoiceClarificationShadow.shouldQuarantine("на 10 делений"), "numeric second turn quarantined")
    verify(VoiceClarificationShadow.shouldQuarantine("на 11 делений"), "unsupported quantity blocked")
    verify(VoiceClarificationShadow.shouldQuarantine("убавь громкость, но не выключай"), "modifiers blocked")
    verify(!VoiceClarificationShadow.shouldQuarantine("включи фонарик"), "unrelated local route preserved")
    verify(VoiceClarificationShadow.shouldQuarantine("убавь громкость."), "punctuation blocked")
    verify(VoiceClarificationShadow.shouldQuarantine("на два деления если играет музыка"), "conditions blocked")
    verify(VoiceClarificationShadow.shouldQuarantine("на два деления; открой камеру"), "mixed request blocked")
    verify(!VoiceClarificationShadow.shouldQuarantine("увеличь громкость"), "other intent unchanged")
    verify(observe("убавь громкость, но не выключай", "v4", 1_000) == null, "modifiers not dropped")
    verify(observe("убавь громкость.", "v5", 1_000) == null, "exact grammar only")

    val first = requireNotNull(observe("Убавь громкость", "v6", 1_000))
    verify(first.meaning.downSteps == null && first.token.revision == 1L, "quantity unknown")
    verify(first.turns.single().id == "v6", "first voice provenance")
    verify(!TaskContext.authorityFor(first.token.taskId), "shadow has no Android authority")
    val second = requireNotNull(observe("на два деления", "v7", 2_000))
    verify(second.token.taskId == first.token.taskId &&
        second.token.generation == first.token.generation, "same task and generation")
    verify(second.token.revision == 2L && second.meaning.downSteps == 2, "quantity filled")
    verify(second.turns.map { it.id } == listOf("v6", "v7"), "both turns retained")
    verify(TaskContext.isMeaningFresh(second.token, 7), "fresh for shadow preview")
    verify(observe("на три деления", "v8", 2_100) == null, "third turn cannot revise")
    verify(!TaskContext.isMeaningFresh(second.token, 7), "unrelated turn clears old meaning")

    val duplicate = requireNotNull(observe("уменьши громкость", "dup", 3_000))
    verify(observe("на 2 деления", "dup", 3_100) == null, "same turn cannot fill slot")
    verify(!TaskContext.isMeaningFresh(duplicate.token, 7), "duplicate clears slot")
    val expired = requireNotNull(observe("сделай громкость тише", "exp", 4_000))
    verify(observe("на одно деление", "exp2", 14_001) == null, "10s deadline")
    verify(!TaskContext.isMeaningFresh(expired.token, 7), "expired task cancelled")
    val backwards = requireNotNull(observe("убавь громкость", "back", 20_000))
    verify(observe("на два деления", "back2", 19_999) == null, "clock reversal")
    verify(!TaskContext.isMeaningFresh(backwards.token, 7), "clock reversal clears task")
    val unsupported = requireNotNull(observe("убавь громкость", "extra", 30_000))
    verify(observe("на два деления если играет музыка", "extra2", 30_100) == null,
        "second turn modifiers cannot be dropped")
    verify(!TaskContext.isMeaningFresh(unsupported.token, 7), "unsupported turn cancels slot")

    val stopped = requireNotNull(observe("убавь громкость", "stop", 40_000))
    AgentCommandCancellation.epoch++
    verify(observe("на два деления", "stop2", 40_100) == null, "STOP rejects old epoch")
    verify(!TaskContext.isMeaningFresh(stopped.token, 7), "STOP invalidates old meaning")
    AgentCommandCancellation.epoch = 7
    val reset = requireNotNull(observe("убавь громкость", "reset", 50_000))
    VoiceClarificationShadow.reset()
    verify(!TaskContext.isMeaningFresh(reset.token, 7), "service teardown clears meaning")
    verify(observe("на два деления", "reset2", 50_100) == null, "no post-reset attachment")
    val disabled = requireNotNull(observe("убавь громкость", "off", 60_000))
    LocalBrainShadowObserver.install(null)
    verify(!VoiceClarificationShadow.shouldQuarantine("на два деления"), "switch OFF restores routing")
    verify(observe("на два деления", "off2", 60_100) == null, "switch OFF")
    verify(!TaskContext.isMeaningFresh(disabled.token, 7), "OFF invalidates context")
    verify(TaskContext.current() == null, "no live task after OFF")
    println("VOICE_CLARIFICATION_SHADOW_PASS $checks")
}
