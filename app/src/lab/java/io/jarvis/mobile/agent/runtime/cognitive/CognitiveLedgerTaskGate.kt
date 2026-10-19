package io.jarvis.mobile.agent.runtime.cognitive

/**
 * Pure Lab-only early binding for externally supplied task evidence.
 * A null ledger is handled later by CognitiveEvidenceReview; a ledger with
 * another task's ID must not enter planning or consume the current event ID.
 * This comparison authenticates neither a ledger nor an Android observation.
 */
internal object CognitiveLedgerTaskGate {
    fun accepts(expectedLedgerTaskId: Long, suppliedLedgerTaskId: Long?): Boolean {
        require(expectedLedgerTaskId > 0L) { "INVALID_LEDGER_TASK_ID" }
        return suppliedLedgerTaskId == null || suppliedLedgerTaskId == expectedLedgerTaskId
    }
}
