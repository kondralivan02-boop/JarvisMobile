package io.jarvis.mobile.voice

import java.util.concurrent.atomic.AtomicLong

/**
 * Passive, process-local start timings. Only elapsed milliseconds are retained:
 * no speech, audio, identifiers, prompts, model text or user data.
 */
object VoiceStartLatency {
    private val requestedAt = AtomicLong(0L)
    private val serviceAt = AtomicLong(0L)
    private val readyAt = AtomicLong(0L)

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    fun requested() {
        serviceAt.set(0L)
        readyAt.set(0L)
        requestedAt.set(nowMs())
    }

    fun serviceStarted() {
        val start = requestedAt.get()
        if (start > 0L && serviceAt.get() == 0L) {
            serviceAt.compareAndSet(0L, nowMs())
        }
    }

    /** Only after local AudioRecord started or Android STT signalled ready. */
    fun listeningReady() {
        val start = requestedAt.get()
        if (start > 0L && readyAt.get() == 0L) {
            readyAt.compareAndSet(0L, nowMs())
        }
    }

    fun diagnostic(): String {
        val start = requestedAt.get()
        if (start == 0L) return "no startup sample"
        fun delta(t: Long): String = if (t < start) "pending" else (t - start).toString()
        return "tap_to_service_ms=${delta(serviceAt.get())}" +
            " tap_to_listen_ready_ms=${delta(readyAt.get())} scope=process-local"
    }

    fun hasReadySample(): Boolean =
        requestedAt.get() != 0L && readyAt.get() >= requestedAt.get()
}
