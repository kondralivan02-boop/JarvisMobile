package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.*

object CognitiveRuntimeFeature {
    fun stamp() = 0L
    fun current(stamp: Long) = false
    fun policy() = AgentExecutionPolicy.stable()
    fun finish(source: CognitivePlanSource, outcome: AgentOrchestrator.Outcome) = Unit
    fun match(command: String): LocalCommandRouter.Match? = null
    fun create(action: Action, taskId: Long, epoch: Long): CognitivePlanSource? = null
}
object CognitiveRuntimeSettings {
    fun attach(context: android.content.Context, panel: android.widget.LinearLayout) = Unit
}
