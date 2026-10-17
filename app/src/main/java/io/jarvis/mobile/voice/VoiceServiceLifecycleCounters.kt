package io.jarvis.mobile.voice

/** Bounded, content-free counters for diagnosing task removal on the actual device. */
internal object VoiceServiceLifecycleCounters {
    enum class Event { FOREGROUND_READY, RECENTS_REMOVED, EXPLICIT_STOP, SERVICE_DESTROYED, FOREGROUND_REJECTED }

    data class Snapshot(
        val foregroundReady: Int = 0,
        val recentsRemoved: Int = 0,
        val recentsRemovedWhileRunning: Int = 0,
        val explicitStops: Int = 0,
        val destroyed: Int = 0,
        val foregroundRejected: Int = 0,
        val lastEvent: Event? = null
    )

    fun record(before: Snapshot, event: Event, wasRunning: Boolean = false): Snapshot {
        fun bump(value: Int): Int = if (value >= 9999) 9999 else value + 1
        val next = when (event) {
            Event.FOREGROUND_READY -> before.copy(foregroundReady = bump(before.foregroundReady))
            Event.RECENTS_REMOVED -> before.copy(
                recentsRemoved = bump(before.recentsRemoved),
                recentsRemovedWhileRunning = if (wasRunning) bump(before.recentsRemovedWhileRunning) else before.recentsRemovedWhileRunning
            )
            Event.EXPLICIT_STOP -> before.copy(explicitStops = bump(before.explicitStops))
            Event.SERVICE_DESTROYED -> before.copy(destroyed = bump(before.destroyed))
            Event.FOREGROUND_REJECTED -> before.copy(foregroundRejected = bump(before.foregroundRejected))
        }
        return next.copy(lastEvent = event)
    }
}
