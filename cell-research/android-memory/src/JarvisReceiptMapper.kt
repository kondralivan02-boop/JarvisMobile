package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.diagnostics.LocalActionEvidence
import io.jarvis.mobile.diagnostics.VoiceTaskTrace
import java.util.UUID

/** Research-only adapter; intentionally NOT installed as a Jarvis action hook. */
object JarvisReceiptMapper {
    fun fromTypedResult(
        action: Action,
        result: Result<String>,
        route: RouteKind,
        sessionId: UUID,
        taskId: Long,
        buildRef: String,
        nowMs: Long,
        eventId: UUID = UUID.randomUUID()
    ): VerifiedActionEvent? {
        // These are the only two readback-backed action kinds verified by
        // LocalActionEvidence at the pinned Jarvis HEAD. No arguments persisted.
        val kind = when (action) {
            is Action.SetFlashlight -> ActionKind.SET_FLASHLIGHT
            is Action.SetVolume -> ActionKind.SET_VOLUME
            else -> return null
        }
        val evidence = when (LocalActionEvidence.classify(action, result)) {
            VoiceTaskTrace.Evidence.STATE_CONFIRMED -> EvidenceKind.STATE_CONFIRMED
            VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED -> EvidenceKind.RETURNED_UNVERIFIED
            VoiceTaskTrace.Evidence.FAILED -> EvidenceKind.FAILED
            VoiceTaskTrace.Evidence.BLOCKED -> EvidenceKind.BLOCKED
            VoiceTaskTrace.Evidence.CANCELLED -> EvidenceKind.CANCELLED
            VoiceTaskTrace.Evidence.NONE -> return null
        }
        return VerifiedActionEvent(eventId, sessionId, taskId, nowMs, route, kind, evidence, buildRef)
    }
}
