package io.jarvis.mobile.cellresearch.contract

import java.util.UUID
import java.util.concurrent.CompletableFuture

/** TEST double, not the real Jarvis. No Android APIs or action implementations. */
class MockJarvis(
    private val memoryEnabled: () -> Boolean = { false },
    private val memory: () -> MemoryContract? = { null }
) {
    enum class Command { GREETING, FLASHLIGHT, STOP }
    enum class Outcome { REPLY_READY, SIMULATED_DISPATCH, BLOCKED, CANCELLED }
    private val simulatedActions = mutableListOf<Command>()
    var cancelled = false
        private set

    /** External authorization/consent only. Never consult memory on command execution. */
    fun execute(command: Command, externallyAuthorized: Boolean, explicitConsent: Boolean): Outcome {
        if (command == Command.STOP) { cancelled = true; return Outcome.CANCELLED }
        if (cancelled) return Outcome.CANCELLED
        if (command == Command.GREETING) return Outcome.REPLY_READY
        if (!externallyAuthorized || !explicitConsent) return Outcome.BLOCKED
        simulatedActions.add(command)
        return Outcome.SIMULATED_DISPATCH // No claim of physical state confirmation.
    }
    fun actionLog(): List<Command> = simulatedActions.toList()

    private fun enabled(): Boolean = try { memoryEnabled() } catch (_: Exception) { false }

    /** Separate optional inspection path; its callbacks can only complete data futures. */
    fun previewHistory(limit: Int = 32): CompletableFuture<HistorySnapshot> {
        val off = HistorySnapshot(MemoryAvailability.OFF)
        val missing = HistorySnapshot(MemoryAvailability.UNAVAILABLE)
        if (!enabled()) return CompletableFuture.completedFuture(off)
        val answer = CompletableFuture<HistorySnapshot>()
        try {
            val source = memory()
            if (source == null) return CompletableFuture.completedFuture(missing)
            source.readHistory(limit.coerceIn(0, 128)).whenComplete { snapshot, error ->
                try {
                    answer.complete(when {
                        !enabled() -> off
                        error != null || snapshot == null -> missing
                        snapshot.availability != MemoryAvailability.AVAILABLE ->
                            HistorySnapshot(snapshot.availability)
                        else -> snapshot.copy(entries = snapshot.entries.takeLast(limit.coerceIn(0, 128)).toList())
                    })
                } catch (_: Exception) { answer.complete(missing) }
            }
        } catch (_: Exception) { answer.complete(missing) }
        return answer
    }

    fun historicalStatus(eventId: UUID): CompletableFuture<HistoricalConfirmation> {
        fun unknown(state: MemoryAvailability) = HistoricalConfirmation(eventId, state)
        if (!enabled()) return CompletableFuture.completedFuture(unknown(MemoryAvailability.OFF))
        val answer = CompletableFuture<HistoricalConfirmation>()
        try {
            val source = memory()
            if (source == null) return CompletableFuture.completedFuture(unknown(MemoryAvailability.UNAVAILABLE))
            source.confirmationStatus(eventId).whenComplete { status, error ->
                answer.complete(when {
                    !enabled() -> unknown(MemoryAvailability.OFF)
                    error != null || status == null || status.eventId != eventId ->
                        unknown(MemoryAvailability.UNAVAILABLE)
                    status.availability != MemoryAvailability.AVAILABLE -> unknown(status.availability)
                    else -> status // Historical claim only; never changes command outcome.
                })
            }
        } catch (_: Exception) { answer.complete(unknown(MemoryAvailability.UNAVAILABLE)) }
        return answer
    }
}
