package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import java.util.UUID

/**
 * CELL-05.3: research-only call-site replacement contract (not installed in Jarvis).
 *
 * The caller must REPLACE, never supplement, one corresponding native
 * TaskEvidenceLedger call with this method. The Android action was already
 * executed by Jarvis. This class cannot initiate or retry Android actions.
 *
 * When disabled or when configuration fails, it calls the original ledger
 * directly and neither builds experience events nor calls the sink.
 * When enabled, the atomic accepted-result bridge calls the real ledger once
 * and returns an event only for a newly accepted receipt. The optional sink
 * runs afterwards and cannot change Jarvis's already accepted result.
 */
class LabEvidenceReceiptPort(
    private val enabled: () -> Boolean = { false },
    private val sink: (VerifiedActionEvent) -> Unit = {},
    private val sessionId: UUID = UUID.randomUUID(),
    private val buildRef: String = "unknown",
    private val nowMs: () -> Long = System::currentTimeMillis
) {
    fun recordLocal(taskId: Long, action: Action, result: Result<String>) {
        if (!isEnabled()) {
            TaskEvidenceLedger.localResult(taskId, action, result)
            return
        }
        // Metadata creation/clock failure must never suppress the existing
        // ledger, which is the authoritative receipt handler.
        val now = try { nowMs() } catch (_: Exception) {
            TaskEvidenceLedger.localResult(taskId, action, result)
            return
        }
        val accepted = AcceptedReceiptBridge.recordLocal(
            action, result, sessionId, taskId, buildRef, now
        )
        publish(accepted)
    }

    /**
     * Use only at Jarvis's confirmed-action call site where a CLOUD task,
     * already WAITING_CONFIRMATION, is finalized by native localResult().
     * Never substitute recordActionResult(): it does not update task status.
     */
    fun recordConfirmedCloudLocalResult(taskId: Long, action: Action, result: Result<String>) {
        if (!isEnabled()) {
            TaskEvidenceLedger.localResult(taskId, action, result)
            return
        }
        val now = try { nowMs() } catch (_: Exception) {
            TaskEvidenceLedger.localResult(taskId, action, result)
            return
        }
        val accepted = AcceptedReceiptBridge.recordConfirmedCloudLocalResult(
            action, result, sessionId, taskId, buildRef, now
        )
        publish(accepted)
    }

    fun recordCloudAction(taskId: Long, action: Action, result: Result<String>) {
        if (!isEnabled()) {
            TaskEvidenceLedger.recordActionResult(taskId, action, result)
            return
        }
        val now = try { nowMs() } catch (_: Exception) {
            TaskEvidenceLedger.recordActionResult(taskId, action, result)
            return
        }
        val accepted = AcceptedReceiptBridge.recordCloudAction(
            action, result, sessionId, taskId, buildRef, now
        )
        publish(accepted)
    }

    private fun isEnabled(): Boolean = try { enabled() } catch (_: Exception) { false }

    private fun publish(event: VerifiedActionEvent?) {
        if (event == null) return
        try { sink(event) } catch (_: Exception) {
            // Do not retroactively fail Android execution because research
            // persistence rejected the optional event.
        }
    }
}
