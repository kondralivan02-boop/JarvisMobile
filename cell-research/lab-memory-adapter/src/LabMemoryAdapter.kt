package io.jarvis.mobile.cellresearch.adapter

import io.jarvis.mobile.cellresearch.EvidenceKind
import io.jarvis.mobile.cellresearch.ExperienceJournal
import io.jarvis.mobile.cellresearch.VerifiedActionEvent
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Research-only optional history API. No planner, authorization or action hooks. */
class LabMemoryAdapter(
    private val packageName: String,
    private val enabled: () -> Boolean = { false },
    private val journalFactory: () -> ExperienceJournal? = { null },
    queueCapacity: Int = 16
) : AutoCloseable {
    enum class Availability { AVAILABLE, OFF, NON_LAB, UNAVAILABLE, BUSY, CLOSED }
    enum class WriteStatus { STORED, NOT_STORED, REJECTED_UNCONFIRMED }
    enum class Confirmation { CONFIRMED_HISTORICAL, UNKNOWN }
    data class Reply<T>(val availability: Availability, val value: T)

    init { require(queueCapacity in 1..64) }
    @Volatile private var closed = false
    // Accessed only by the single worker. Factory/key/storage initialization is lazy.
    private var journal: ExperienceJournal? = null
    private val worker = ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
        ArrayBlockingQueue(queueCapacity),
        { job -> Thread(job, "cell-lab-memory-adapter").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy())

    /** Caller must supply a trusted typed receipt, never model text or a guessed outcome. */
    fun writeVerified(event: VerifiedActionEvent): CompletableFuture<Reply<WriteStatus>> {
        val state = availability()
        if (state != Availability.AVAILABLE)
            return CompletableFuture.completedFuture(Reply(state, WriteStatus.NOT_STORED))
        if (event.evidence != EvidenceKind.STATE_CONFIRMED)
            return CompletableFuture.completedFuture(Reply(state, WriteStatus.REJECTED_UNCONFIRMED))
        return submit(WriteStatus.NOT_STORED) { storage ->
            if (storage.append(event)) WriteStatus.STORED else WriteStatus.NOT_STORED
        }
    }

    /** Historical observations only. A failure/missing backend returns an empty list. */
    fun readVerified(limit: Int = 32): CompletableFuture<Reply<List<VerifiedActionEvent>>> =
        submit(emptyList()) { storage ->
            storage.historicalSnapshot().filter { it.evidence == EvidenceKind.STATE_CONFIRMED }
                .takeLast(limit.coerceIn(0, 128))
        }

    /** UNKNOWN also covers missing/off/broken memory; never an Android execution failure. */
    fun confirmationStatus(eventId: UUID): CompletableFuture<Reply<Confirmation>> =
        submit(Confirmation.UNKNOWN) { storage ->
            if (storage.historicalSnapshot().any {
                    it.eventId == eventId && it.evidence == EvidenceKind.STATE_CONFIRMED
                }) Confirmation.CONFIRMED_HISTORICAL else Confirmation.UNKNOWN
        }

    private fun availability(): Availability = when {
        closed -> Availability.CLOSED
        packageName != "io.jarvis.mobile.lab" -> Availability.NON_LAB
        !try { enabled() } catch (_: Exception) { false } -> Availability.OFF
        else -> Availability.AVAILABLE
    }

    private fun <T> submit(neutral: T, operation: (ExperienceJournal) -> T): CompletableFuture<Reply<T>> {
        val initial = availability()
        if (initial != Availability.AVAILABLE) return CompletableFuture.completedFuture(Reply(initial, neutral))
        val completion = CompletableFuture<Reply<T>>()
        try {
            worker.execute {
                // OFF/close may occur while queued; do not initialize or access storage then.
                val current = availability()
                if (current != Availability.AVAILABLE) {
                    completion.complete(Reply(current, neutral))
                    return@execute
                }
                try {
                    val storage = journal ?: journalFactory()?.also { journal = it }
                    if (storage == null) completion.complete(Reply(Availability.UNAVAILABLE, neutral))
                    else {
                        val afterOpen = availability()
                        if (afterOpen != Availability.AVAILABLE) completion.complete(Reply(afterOpen, neutral))
                        else completion.complete(Reply(Availability.AVAILABLE, operation(storage)))
                    }
                } catch (_: Exception) {
                    completion.complete(Reply(Availability.UNAVAILABLE, neutral))
                }
            }
        } catch (_: RuntimeException) {
            completion.complete(Reply(if (closed) Availability.CLOSED else Availability.BUSY, neutral))
        }
        return completion
    }

    /** Nonblocking. Queued requests finish CLOSED; an already executing IO may finish. */
    override fun close() { closed = true; worker.shutdown() }
}
