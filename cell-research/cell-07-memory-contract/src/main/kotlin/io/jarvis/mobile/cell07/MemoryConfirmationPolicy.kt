package io.jarvis.mobile.cell07

/**
 * Rules for confirming CELL records.
 * AI output alone cannot confirm memory.
 */
interface MemoryConfirmationPolicy {
    fun canConfirm(
        candidate: MemoryRecord,
        confirmationSource: String
    ): Boolean
}
