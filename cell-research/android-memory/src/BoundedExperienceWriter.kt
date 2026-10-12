package io.jarvis.mobile.cellresearch

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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

    /** Does not wait for disk or encryption. Disabled mode schedules no work. */
    fun offer(event: VerifiedActionEvent): Boolean {
        val on = try { enabled() } catch (_: Exception) { false }
        if (!on) return false
        attempted.incrementAndGet()
        return try {
            executor.execute {
                // The flag can switch off after enqueue but before the write.
                val success = try { enabled() && observer.onVerifiedOutcome(event) }
                              catch (_: Exception) { false }
                if (success) saved.incrementAndGet() else dropped.incrementAndGet()
            }
            true
        } catch (_: RuntimeException) {
            // Saturation, executor shutdown or worker-start failure must not
            // interfere with the already executed Android action.
            dropped.incrementAndGet()
            false
        }
    }

    data class Counters(val offered: Int, val saved: Int, val dropped: Int, val pending: Int)
    fun counters(): Counters = Counters(attempted.get(), saved.get(), dropped.get(), executor.queue.size)

    /** Nonblocking shutdown; queued tasks already accepted are best-effort only. */
    override fun close() { executor.shutdown() }

    /** For host tests only; never block the Android UI or microphone thread. */
    fun awaitTerminationForTest(timeoutMs: Long): Boolean =
        executor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
}
