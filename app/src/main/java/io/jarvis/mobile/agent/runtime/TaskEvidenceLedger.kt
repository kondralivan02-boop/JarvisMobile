package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.diagnostics.LocalActionEvidence
import io.jarvis.mobile.diagnostics.VoiceTaskTrace
import java.util.LinkedHashMap

/**
 * Passive, in-process task ledger. No speech, arguments, model text, contacts or screenshots.
 * A model response, a successful dispatch and verified device state are different facts.
 * This is not a persistent memory store or a replacement for Android safety gates.
 */
object TaskEvidenceLedger {
    enum class Route { UNKNOWN, LOCAL, CLOUD }
    enum class Status {
        RUNNING, WAITING_CONFIRMATION, STATE_CONFIRMED, RETURNED_UNVERIFIED,
        BLOCKED, FAILED, CANCELLED
    }

    data class Snapshot(
        val id: Long,
        val route: Route,
        val status: Status,
        val evidence: VoiceTaskTrace.Evidence,
        val updatedAtMs: Long
    )

    private const val MAX_TASKS = 32
    private val tasks = LinkedHashMap<Long, Snapshot>()

    @Synchronized
    fun begin(id: Long) {
        require(id > 0L)
        if (tasks.containsKey(id)) return
        tasks[id] = Snapshot(id, Route.UNKNOWN, Status.RUNNING, VoiceTaskTrace.Evidence.NONE, clock())
        while (tasks.size > MAX_TASKS) tasks.remove(tasks.keys.first())
    }

    @Synchronized
    fun route(id: Long, route: Route) = mutate(id) { current ->
        if (current.status != Status.RUNNING) current else current.copy(route = route)
    }

    @Synchronized
    fun pendingConfirmation(id: Long) = mutate(id) { current ->
        if (current.status != Status.RUNNING) current else current.copy(status = Status.WAITING_CONFIRMATION)
    }

    @Synchronized
    fun localResult(id: Long, action: Action, result: Result<String>) = mutate(id) { current ->
        if (terminal(current.status)) current else {
            val evidence = LocalActionEvidence.classify(action, result)
            current.copy(status = statusFor(evidence), evidence = evidence)
        }
    }

    /** Cloud text is never promoted to STATE_CONFIRMED without typed action receipts. */
    @Synchronized
    fun modelReturned(id: Long) = mutate(id) { current ->
        if (terminal(current.status)) current else current.copy(
            status = Status.RETURNED_UNVERIFIED,
            evidence = VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED
        )
    }

    @Synchronized
    fun blocked(id: Long) = conclude(id, Status.BLOCKED, VoiceTaskTrace.Evidence.BLOCKED)

    @Synchronized
    fun failed(id: Long) = conclude(id, Status.FAILED, VoiceTaskTrace.Evidence.FAILED)

    @Synchronized
    fun cancelled(id: Long) = conclude(id, Status.CANCELLED, VoiceTaskTrace.Evidence.CANCELLED)

    @Synchronized
    fun get(id: Long): Snapshot? = tasks[id]

    @Synchronized
    fun recent(limit: Int = 8): List<Snapshot> = tasks.values.toList().takeLast(limit.coerceIn(0, MAX_TASKS))

    @Synchronized
    fun diagnostic(): String = recent().joinToString("; ") {
        "#${it.id}:${it.route.name}/${it.status.name}"
    }.ifBlank { "no task evidence in this process" }

    @Synchronized
    internal fun resetForTest() = tasks.clear()

    private fun conclude(id: Long, status: Status, evidence: VoiceTaskTrace.Evidence) = mutate(id) { current ->
        if (terminal(current.status)) current else current.copy(status = status, evidence = evidence)
    }

    private fun mutate(id: Long, operation: (Snapshot) -> Snapshot) {
        val current = tasks[id] ?: return
        val next = operation(current)
        if (next != current) tasks[id] = next.copy(updatedAtMs = clock())
    }

    private fun statusFor(evidence: VoiceTaskTrace.Evidence): Status = when (evidence) {
        VoiceTaskTrace.Evidence.STATE_CONFIRMED -> Status.STATE_CONFIRMED
        VoiceTaskTrace.Evidence.FAILED -> Status.FAILED
        VoiceTaskTrace.Evidence.BLOCKED -> Status.BLOCKED
        VoiceTaskTrace.Evidence.CANCELLED -> Status.CANCELLED
        else -> Status.RETURNED_UNVERIFIED
    }

    private fun terminal(status: Status): Boolean = when (status) {
        Status.RUNNING, Status.WAITING_CONFIRMATION -> false
        else -> true
    }

    private fun clock(): Long = System.nanoTime() / 1_000_000L
}
