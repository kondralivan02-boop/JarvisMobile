package io.jarvis.mobile.cellresearch.contract

import java.util.UUID
import java.util.concurrent.CompletionStage

/** Read-only untrusted history. No writes, commands, callbacks or authorization API. */
interface MemoryContract {
    fun readHistory(limit: Int): CompletionStage<HistorySnapshot>
    fun confirmationStatus(eventId: UUID): CompletionStage<HistoricalConfirmation>
}

enum class MemoryAvailability { AVAILABLE, OFF, UNAVAILABLE }
enum class HistoricalKind { FLASHLIGHT, VOLUME }
enum class Confirmation { CONFIRMED_HISTORICAL, UNKNOWN }

/** Historical evidence is not current device state, consent or execution permission. */
data class HistoricalEntry(
    val eventId: UUID,
    val observedAtEpochMs: Long,
    val kind: HistoricalKind,
    val confirmation: Confirmation = Confirmation.UNKNOWN
)
data class HistorySnapshot(
    val availability: MemoryAvailability,
    val entries: List<HistoricalEntry> = emptyList()
)
data class HistoricalConfirmation(
    val eventId: UUID,
    val availability: MemoryAvailability,
    val confirmation: Confirmation = Confirmation.UNKNOWN
)
