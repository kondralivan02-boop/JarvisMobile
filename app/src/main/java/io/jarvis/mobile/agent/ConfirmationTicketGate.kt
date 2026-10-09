package io.jarvis.mobile.agent

/**
 * Process-local, one-time authorization for a specific pending Android action.
 *
 * Ticket validity is bound to the process-wide command cancellation epoch.
 * Only one confirmation may be pending across text and foreground voice.
 * This does not authorize the action: OwnerGate and ActionEngine checks still apply.
 */
object ConfirmationTicketGate {
    data class Ticket internal constructor(val id: Long, val cancellationEpoch: Long)

    private data class Pending(val ticket: Ticket, val action: Action)

    private var nextId = 0L
    private var pending: Pending? = null

    /**
     * The requester MUST supply the epoch captured when its command began.
     * A slow/stale model result cannot issue a valid ticket after cancellation.
     */
    @Synchronized
    fun issue(action: Action, expectedEpoch: Long): Ticket? {
        if (!AgentCommandCancellation.isActive(expectedEpoch)) return null
        nextId += 1L
        val ticket = Ticket(nextId, expectedEpoch)
        pending = Pending(ticket, action)
        return ticket
    }

    /**
     * Consumes a ticket whether active or stale. A second consume cannot succeed.
     * Cancellation can race with execution; the worker must ALSO check
     * its commandIsActive before dispatching any Android action.
     */
    @Synchronized
    fun consume(ticket: Ticket?, action: Action): Boolean {
        val current = pending ?: return false
        if (ticket == null || current.ticket != ticket || current.action != action) {
            return false
        }
        pending = null
        return AgentCommandCancellation.isActive(ticket.cancellationEpoch)
    }

    @Synchronized
    fun discard(ticket: Ticket?) {
        if (pending?.ticket == ticket) pending = null
    }

    @Synchronized
    fun invalidateAll() {
        pending = null
    }

    @Synchronized
    internal fun resetForTest() {
        nextId = 0L
        pending = null
    }
}
