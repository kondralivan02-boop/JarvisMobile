package io.jarvis.mobile.agent

import java.util.concurrent.CancellationException

/**
 * Safely classifies failures while observing the *current* Android operation target.
 * This is a fail-closed decision, not an operation permit, retry or confirmation.
 * No exception messages, screen data or action arguments are retained.
 */
object OperationPreflight {
    sealed class Decision<out T> {
        data class Ready<T>(val value: T) : Decision<T>()
        object Blocked : Decision<Nothing>()
        object Cancelled : Decision<Nothing>()
    }

    fun <T> inspect(isActive: () -> Boolean, snapshot: () -> T): Decision<T> {
        if (!isActive()) return Decision.Cancelled
        return try {
            val value = snapshot()
            if (isActive()) Decision.Ready(value) else Decision.Cancelled
        } catch (_: CancellationException) {
            Decision.Cancelled
        } catch (_: SecurityException) {
            if (isActive()) Decision.Blocked else Decision.Cancelled
        } catch (_: IllegalStateException) {
            if (isActive()) Decision.Blocked else Decision.Cancelled
        }
    }
}
