package io.jarvis.mobile.cellresearch

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lab-only candidate, not wired into Android. Never IO on the caller thread.
 * Fixed-size in-memory task queue; rejected events are counted and dropped.
 * This is best-effort telemetry, NOT crash-durable exactly-once delivery.
 */
class BoundedExperienceWriter(
    private val observer: SafeExperienceObserver,
    private val enabled: () -> Boolean = { false },
    queueCapacity: Int = 32
) : AutoCloseable {
    init { require(queueCapacity in 1..256) }
    private val attempted = AtomicInteger(0)
    private val saved = AtomicInteger(0)
    private val dropped = AtomicInteger(0)
    // Serializes event submissions, deletion barriers and shutdown. The worker
    // is single-threaded; IO never occurs on the thread requesting deletion.
    private val submissions = Any()
    private val generation = AtomicLong(0L)
    private val executor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(queueCapacity),
        ThreadFactory { runnable ->
            Thread(runnable, "cell-experience-writer").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        },
        ThreadPoolExecutor.AbortPolicy()
    )

    private inner class EventWrite(
        private val event: VerifiedActionEvent,
        private val acceptedGeneration: Long
    ) : Runnable {
        override fun run() {
            // Old queue entries must not be written after a user requests erase.
            // An already-running append may finish, but the erase barrier runs
            // *after* it on this same executor before deletion is confirmed.
            val success = try {
                acceptedGeneration == generation.get() && enabled() &&
                    observer.onVerifiedOutcome(event)
            } catch (_: Exception) { false }
            if (success) saved.incrementAndGet() else dropped.incrementAndGet()
        }
    }

    /** Does not wait for disk or encryption. Disabled mode schedules no work. */
    fun offer(event: VerifiedActionEvent): Boolean = synchronized(submissions) {
        val on = try { enabled() } catch (_: Exception) { false }
        if (!on) return@synchronized false
        attempted.incrementAndGet()
        try {
            executor.execute(EventWrite(event, generation.get()))
            true
        } catch (_: RuntimeException) {
            // Saturation, shutdown and thread start failures are best-effort drops.
            dropped.incrementAndGet()
            false
        }
    }

    /**
     * Explicit privacy deletion for THIS writer and its single owning journal.
     * Never call the journal's direct erase concurrently with an active writer.
     * Returns a completion that is true ONLY after storage deletion succeeded.
     * Do not wait for it on UI, microphone or Android action threads.
     * If the bounded queue has no space for the barrier, returns false.
     */
    fun eraseHistoryAsync(): CompletableFuture<Boolean> = synchronized(submissions) {
        val result = CompletableFuture<Boolean>()
        if (executor.isShutdown) {
            result.complete(false)
            return@synchronized result
        }
        // Prevent stale work that was accepted before the user's request from
        // reappearing. Remove queued writes but keep prior delete barriers so
        // their completion futures cannot be stranded by a second request.
        generation.incrementAndGet()
        for (job in executor.queue.toList()) {
            if (job is EventWrite && executor.queue.remove(job)) {
                dropped.incrementAndGet()
            }
        }
        try {
            // Runs after the sole worker's current in-flight write, ensuring
            // the encrypted journal and staging file are erased last.
            executor.execute {
                var success = false
                try { success = observer.eraseByUserRequest() }
                finally { result.complete(success) }
            }
        } catch (_: RuntimeException) {
            // Never claim deletion when shutdown/saturation prevented a barrier.
            result.complete(false)
        }
        result
    }

    data class Counters(val offered: Int, val saved: Int, val dropped: Int, val pending: Int)
    fun counters(): Counters = Counters(attempted.get(), saved.get(), dropped.get(), executor.queue.size)

    /** Nonblocking shutdown; queued tasks already accepted are best-effort only. */
    override fun close() = synchronized(submissions) { executor.shutdown() }

    /** For host tests only; never block the Android UI or microphone thread. */
    fun awaitTerminationForTest(timeoutMs: Long): Boolean =
        executor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
}
