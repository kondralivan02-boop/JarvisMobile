package io.jarvis.mobile.agent.runtime
import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.diagnostics.VoiceTaskTrace

data class AgentEvent(val kind: Kind, val requests: Int) {
    enum class Kind { CONFIRM_ATTEMPTED, LOCAL_RETURNED, PLANNER_RETURNED }
}
data class AgentState(val sequence: Long = 0L, val lastEvent: AgentEvent? = null)
object CompletionVerifier {
    data class Verdict(val evidence: VoiceTaskTrace.Evidence, val reply: String)
    fun local(action: Action, result: Result<String>, confirmedReply: String): Verdict {
        val e = if (result.isSuccess) VoiceTaskTrace.Evidence.STATE_CONFIRMED else when(result.exceptionOrNull()) {
            is java.util.concurrent.CancellationException -> VoiceTaskTrace.Evidence.CANCELLED
            is SecurityException -> VoiceTaskTrace.Evidence.BLOCKED
            else -> VoiceTaskTrace.Evidence.FAILED
        }
        return Verdict(e, if (e == VoiceTaskTrace.Evidence.STATE_CONFIRMED) confirmedReply else e.name)
    }
}
