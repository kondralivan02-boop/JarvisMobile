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
        val updatedAtMs: Long,
        val startedAtMs: Long,
        val durationMs: Long? = null,
        val hadConfirmation: Boolean = false,
        val actionCount: Int = 0,
        val confirmedActionCount: Int = 0
    )

    private const val MAX_TASKS = 32
    private val tasks = LinkedHashMap<Long, Snapshot>()

    @Synchronized
    fun begin(id: Long) {
        require(id > 0L)
        if (tasks.containsKey(id)) return
        val now = clock()
        tasks[id] = Snapshot(id, Route.UNKNOWN, Status.RUNNING, VoiceTaskTrace.Evidence.NONE, now, now)
        while (tasks.size > MAX_TASKS) tasks.remove(tasks.keys.first())
    }

    @Synchronized
    fun route(id: Long, route: Route) = mutate(id) { current ->
        if (current.status != Status.RUNNING) current else current.copy(route = route)
    }

    @Synchronized
    fun pendingConfirmation(id: Long) = mutate(id) { current ->
        if (current.status != Status.RUNNING) current else current.copy(
            status = Status.WAITING_CONFIRMATION,
            hadConfirmation = true
        )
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

    /**
     * Aggregate only typed receipts produced by AgentOrchestrator for actions it
     * actually attempted. Model prose and legacy Outcome.results strings are not
     * accepted as completion evidence.
     */
    @Synchronized
    fun cloudResult(
        id: Long,
        receipts: List<ActionReceipt>
    ): VoiceTaskTrace.Evidence {
        val evidence = classifyCloudReceipts(receipts)
        val confirmedActions =
            receipts.count {
                it.evidence == VoiceTaskTrace.Evidence.STATE_CONFIRMED
            }
        mutate(id) { current ->
            if (terminal(current.status)) current else current.copy(
                status = statusFor(evidence),
                evidence = evidence,
                actionCount = receipts.size,
                confirmedActionCount = confirmedActions
            )
        }
        return tasks[id]?.evidence ?: evidence
    }

    internal fun classifyCloudReceipts(
        receipts: List<ActionReceipt>
    ): VoiceTaskTrace.Evidence {
        if (receipts.isEmpty()) {
            return VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED
        }
        val evidence = receipts.map { it.evidence }
        return when {
            VoiceTaskTrace.Evidence.CANCELLED in evidence ->
                VoiceTaskTrace.Evidence.CANCELLED
            VoiceTaskTrace.Evidence.BLOCKED in evidence ->
                VoiceTaskTrace.Evidence.BLOCKED
            VoiceTaskTrace.Evidence.FAILED in evidence ->
                VoiceTaskTrace.Evidence.FAILED
            // Positive action receipts prove only those Android actions. They do
            // not prove that the original cloud task/intent is complete. A future
            // TaskContract/CompletionVerifier must make that stronger decision.
            else ->
                VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED
        }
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
        val actions =
            if (it.route == Route.CLOUD && it.actionCount > 0) {
                ":a=${it.confirmedActionCount}/${it.actionCount}"
            } else {
                ""
            }
        "#${it.id}:${it.route.name}/${it.status.name}$actions"
    }.ifBlank { "no task evidence in this process" }

    /**
     * Time from entering the voice command path to terminal return.
     * Excludes human-confirmed tasks, which include unbounded user waiting.
     * Only the latest bounded in-process outcomes are sampled.
     * Excludes STT/wake-word detection and final TTS; cloud time includes network wait,
     * but does not isolate network vs model latency.
     */
    @Synchronized
    fun latencyDiagnostic(): String {
        val completed = tasks.values.filter {
            !it.hadConfirmation &&
                it.durationMs != null &&
                (it.status == Status.STATE_CONFIRMED || it.status == Status.RETURNED_UNVERIFIED)
        }
        fun summary(route: Route): String {
            val values = completed.filter { it.route == route }
                .mapNotNull { it.durationMs }
                .sorted()
            if (values.isEmpty()) return "${route.name.lowercase()}_n=0"
            fun percentile(numerator: Int, denominator: Int): Long =
                values[((values.size - 1) * numerator) / denominator]
            return "${route.name.lowercase()}_n=${values.size}" +
                " p50_ms=${percentile(1, 2)} p90_ms=${percentile(9, 10)}"
        }
        return summary(Route.LOCAL) + "; " + summary(Route.CLOUD)
    }

    @Synchronized
    internal fun resetForTest() = tasks.clear()

    private fun conclude(id: Long, status: Status, evidence: VoiceTaskTrace.Evidence) = mutate(id) { current ->
        if (terminal(current.status)) current else current.copy(status = status, evidence = evidence)
    }

    private fun mutate(id: Long, operation: (Snapshot) -> Snapshot) {
        val current = tasks[id] ?: return
        val next = operation(current)
        if (next != current) {
            val now = clock()
            tasks[id] = next.copy(
                updatedAtMs = now,
                durationMs = if (!terminal(current.status) && terminal(next.status)) {
                    (now - current.startedAtMs).coerceAtLeast(0L)
                } else {
                    current.durationMs
                }
            )
        }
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
