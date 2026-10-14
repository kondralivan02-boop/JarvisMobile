package io.jarvis.mobile.cell07

/**
 * CELL-07 candidate lifecycle contract.
 *
 * A candidate is not memory until explicit confirmation exists.
 * Memory confirmation never grants permission or execution authority.
 */
interface MemoryCandidateFlow {
    suspend fun createCandidate(candidate: MemoryRecord): MemoryRecord
    suspend fun confirm(candidateId: String): MemoryRecord
    suspend fun revoke(recordId: String)
}
