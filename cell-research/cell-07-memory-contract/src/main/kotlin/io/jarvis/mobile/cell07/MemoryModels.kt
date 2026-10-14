package io.jarvis.mobile.cell07

sealed interface MemoryResult {
    data class Available(val records: List<MemoryRecord>) : MemoryResult
    data object Empty : MemoryResult
    data object Off : MemoryResult
    data object Unavailable : MemoryResult
}

data class MemoryQuery(
    val scope: String? = null,
    val limit: Int = 10
)

data class MemoryRecord(
    val id: String,
    val type: MemoryType,
    val content: String,
    val status: MemoryStatus
)

enum class MemoryType {
    USER_INSTRUCTION,
    PREFERENCE,
    BEHAVIORAL_CORRECTION,
    PROJECT_CONTEXT,
    TEMPORARY_CONTEXT
}

enum class MemoryStatus {
    CANDIDATE,
    CONFIRMED,
    EXPIRED,
    REVOKED
}
