package io.jarvis.mobile.cellresearch.integration

import io.jarvis.mobile.cellresearch.ActionKind
import io.jarvis.mobile.cellresearch.adapter.LabMemoryAdapter
import io.jarvis.mobile.cellresearch.contract.*
import java.util.UUID
import java.util.concurrent.CompletionStage

/** TEST-only read bridge. Writer/adapter are not exposed through MemoryContract. */
class AdapterMemoryContract(private val adapter: LabMemoryAdapter) : MemoryContract {
    private fun state(availability: LabMemoryAdapter.Availability) = when (availability) {
        LabMemoryAdapter.Availability.AVAILABLE -> MemoryAvailability.AVAILABLE
        LabMemoryAdapter.Availability.OFF -> MemoryAvailability.OFF
        else -> MemoryAvailability.UNAVAILABLE
    }

    override fun readHistory(limit: Int): CompletionStage<HistorySnapshot> =
        adapter.readVerified(limit).handle { reply, error ->
            if (error != null || reply == null) HistorySnapshot(MemoryAvailability.UNAVAILABLE)
            else {
                val available = state(reply.availability)
                HistorySnapshot(available, if (available != MemoryAvailability.AVAILABLE) emptyList() else
                    reply.value.map { event ->
                        HistoricalEntry(event.eventId, event.createdAtMs, when (event.action) {
                            ActionKind.SET_FLASHLIGHT -> HistoricalKind.FLASHLIGHT
                            ActionKind.SET_VOLUME -> HistoricalKind.VOLUME
                        }, Confirmation.CONFIRMED_HISTORICAL)
                    })
            }
        }

    override fun confirmationStatus(eventId: UUID): CompletionStage<HistoricalConfirmation> =
        adapter.confirmationStatus(eventId).handle { reply, error ->
            if (error != null || reply == null) HistoricalConfirmation(eventId, MemoryAvailability.UNAVAILABLE)
            else {
                val available = state(reply.availability)
                HistoricalConfirmation(eventId, available,
                    if (available == MemoryAvailability.AVAILABLE &&
                        reply.value == LabMemoryAdapter.Confirmation.CONFIRMED_HISTORICAL)
                        Confirmation.CONFIRMED_HISTORICAL else Confirmation.UNKNOWN)
            }
        }
}
