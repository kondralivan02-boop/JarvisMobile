package io.jarvis.mobile.cell07

/**
 * Management boundary for CELL memory.
 *
 * This API is separate from MemoryProvider.
 * It does not execute actions and does not grant permissions.
 */
interface MemoryManagement {
    suspend fun confirm(candidate: MemoryRecord): MemoryMutationResult
    suspend fun revoke(recordId: String): MemoryMutationResult
    suspend fun delete(recordId: String): MemoryMutationResult
    suspend fun wipe(): MemoryMutationResult
}

sealed interface MemoryMutationResult {
    data class Success(val recordId: String? = null) : MemoryMutationResult
    data object Rejected : MemoryMutationResult
    data object Unavailable : MemoryMutationResult
}
