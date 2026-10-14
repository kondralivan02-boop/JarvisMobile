package io.jarvis.mobile.cell07

/**
 * Privileged memory management boundary.
 *
 * Separate from read access.
 */
interface MemoryManagementContract {
    suspend fun confirm(candidateId: String): Boolean
    suspend fun revoke(recordId: String): Boolean
    suspend fun delete(recordId: String): Boolean
    suspend fun wipe(): Boolean
}
