package io.jarvis.mobile.hearing

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Only preloads an opted-in Lab speech backend. It NEVER opens a microphone.
 * Exactly one idle native backend may be retained for a short, bounded window.
 * The hearing worker takes exclusive ownership; late idle models are closed.
 */
object HearingBackendWarmup {
    private const val IDLE_TTL_SECONDS = 20L
    private val lock = Any()
    private val loader = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "jarvis-hearing-prewarm").apply { isDaemon = true }
    }
    private class Slot(val future: CompletableFuture<HearingBackend>) {
        var claimed = false
        var expiry: ScheduledFuture<*>? = null
    }
    private var idle: Slot? = null

    fun prewarm(factory: () -> HearingBackend) {
        val slot = synchronized(lock) {
            if (idle != null) return
            Slot(CompletableFuture<HearingBackend>()).also { idle = it }
        }
        loader.execute {
            try {
                val backend = factory()
                synchronized(lock) {
                    if (slot.claimed) {
                        slot.future.complete(backend)
                    } else if (idle === slot) {
                        slot.future.complete(backend)
                        slot.expiry = loader.schedule({ expire(slot) }, IDLE_TTL_SECONDS, TimeUnit.SECONDS)
                    } else {
                        runCatching { backend.close() }
                        slot.future.completeExceptionally(IllegalStateException("HEARING_WARMUP_EXPIRED"))
                    }
                }
            } catch (error: Throwable) {
                synchronized(lock) {
                    if (idle === slot) idle = null
                    slot.future.completeExceptionally(error)
                }
            }
        }
    }

    /** Called only on HearingEngine's background worker. No UI-thread waits. */
    fun takeOrCreate(factory: () -> HearingBackend): HearingBackend {
        val slot = synchronized(lock) {
            idle?.also {
                idle = null
                it.claimed = true
                it.expiry?.cancel(false)
            }
        } ?: return factory()
        // An in-flight warmup may still be loading. Preserve its single ownership.
        return try {
            slot.future.get()
        } catch (error: java.util.concurrent.ExecutionException) {
            throw (error.cause ?: error)
        }
    }

    fun releaseIdle() {
        val cached = synchronized(lock) {
            idle?.also {
                idle = null
                it.expiry?.cancel(false)
            }
        } ?: return
        val model = cached.future.getNow(null)
        if (model != null) loader.execute { runCatching { model.close() } }
    }

    private fun expire(slot: Slot) {
        val backend = synchronized(lock) {
            if (idle !== slot || slot.claimed) return
            idle = null
            slot.future.getNow(null)
        }
        if (backend != null) runCatching { backend.close() }
    }
}
