package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import java.util.UUID

/**
 * CELL-05.2 research-only replacement for a receipt-to-ledger call site.
 * It must NEVER be used in addition to the original ledger call: it calls the
 * real ledger exactly once under its own monitor and emits a candidate only
 * when that particular call incremented accepted action receipts.
 *
 * No Android app call site is wired to this experimental bridge yet.
 * A stored accepted action is historical, not proof of a completed task or
 * current Android state. This bridge does not grant permissions or run actions.
 */
object AcceptedReceiptBridge {
    private fun accepted(
        action: Action,
        result: Result<String>,
        route: RouteKind,
        sessionId: UUID,
        taskId: Long,
        buildRef: String,
        nowMs: Long,
        eventId: UUID,
        confirmedCloudFollowUp: Boolean = false,
        record: () -> Unit
    ): VerifiedActionEvent? = synchronized(TaskEvidenceLedger) {
        val before = TaskEvidenceLedger.get(taskId) ?: return@synchronized null
        val expectedRoute = when (route) {
            RouteKind.LOCAL -> TaskEvidenceLedger.Route.LOCAL
            RouteKind.CLOUD -> TaskEvidenceLedger.Route.CLOUD
        }
        // Preserve the original ledger call even if the route is UNKNOWN/mismatched;
        // the *experimental candidate* must then fail closed. This prevents a
        // research-only adapter from accidentally suppressing Jarvis diagnostics.
        record()
        val after = TaskEvidenceLedger.get(taskId) ?: return@synchronized null
        if (before.route != expectedRoute ||
            (confirmedCloudFollowUp &&
                (before.status != TaskEvidenceLedger.Status.WAITING_CONFIRMATION || !before.hadConfirmation)) ||
            after.actionReceipts.total != before.actionReceipts.total + 1
        ) return@synchronized null
        // Record acceptance is already committed: bad experimental metadata
        // must never make an existing Android action appear to fail.
        try {
            JarvisReceiptMapper.fromTypedResult(
                action, result, route, sessionId, taskId, buildRef, nowMs, eventId
            )
        } catch (_: Exception) { null }
    }

    fun recordLocal(
        action: Action,
        result: Result<String>,
        sessionId: UUID,
        taskId: Long,
        buildRef: String,
        nowMs: Long,
        eventId: UUID = UUID.randomUUID()
    ): VerifiedActionEvent? = accepted(
        action, result, RouteKind.LOCAL, sessionId, taskId, buildRef, nowMs, eventId
    ) { TaskEvidenceLedger.localResult(taskId, action, result) }

    /**
     * CELL-05.8: a cloud-routed task may be resumed by an explicitly confirmed
     * Android action, recorded by Jarvis via localResult (NOT recordActionResult).
     * Retain that exact native call and its terminal status semantics, but emit
     * the historical action event with route CLOUD only if this task was already
     * WAITING_CONFIRMATION. Ticket validity / permission remains Jarvis's job.
     */
    fun recordConfirmedCloudLocalResult(
        action: Action,
        result: Result<String>,
        sessionId: UUID,
        taskId: Long,
        buildRef: String,
        nowMs: Long,
        eventId: UUID = UUID.randomUUID()
    ): VerifiedActionEvent? = accepted(
        action, result, RouteKind.CLOUD, sessionId, taskId, buildRef, nowMs,
        eventId, confirmedCloudFollowUp = true
    ) { TaskEvidenceLedger.localResult(taskId, action, result) }

    fun recordCloudAction(
        action: Action,
        result: Result<String>,
        sessionId: UUID,
        taskId: Long,
        buildRef: String,
        nowMs: Long,
        eventId: UUID = UUID.randomUUID()
    ): VerifiedActionEvent? = accepted(
        action, result, RouteKind.CLOUD, sessionId, taskId, buildRef, nowMs, eventId
    ) { TaskEvidenceLedger.recordActionResult(taskId, action, result) }
}
