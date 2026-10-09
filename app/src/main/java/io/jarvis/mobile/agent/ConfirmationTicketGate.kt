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

    @Synchronized
    fun issue(action: Action): Ticket {
        nextId += 1L
        val ticket = Ticket(nextId, AgentCommandCancellation.snapshot())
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
