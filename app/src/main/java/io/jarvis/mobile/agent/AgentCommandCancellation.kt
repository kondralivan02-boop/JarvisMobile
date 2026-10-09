package io.jarvis.mobile.agent

import java.util.concurrent.atomic.AtomicLong

/**
 * Process-wide cancellation epoch. A command captures a snapshot after
 * acquiring AgentExecutionGate and checks it before each new action/result.
 * Cancellation cannot undo an Android action already dispatched.
 */
object AgentCommandCancellation {
    private val epoch = AtomicLong(0L)

    fun snapshot(): Long = epoch.get()

    fun cancel(): Long {
        val next = epoch.incrementAndGet()
        ConfirmationTicketGate.invalidateAll()
        return next
    }

    fun isActive(snapshot: Long): Boolean = epoch.get() == snapshot
}
