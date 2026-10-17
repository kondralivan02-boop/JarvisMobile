package io.jarvis.mobile.voice

import android.content.Context
import android.content.SharedPreferences
import io.jarvis.mobile.BuildConfig

/** Passive, Lab-only lifecycle counters. No audio, speech, arguments, secrets or permissions. */
internal object VoiceServiceLifecycleTrace {
    private const val PREFS = "voice_service_lifecycle"
    private val lock = Any()

    fun record(
        context: Context,
        event: VoiceServiceLifecycleCounters.Event,
        wasRunning: Boolean = false
    ) {
        if (!BuildConfig.APPLICATION_ID.endsWith(".lab")) return
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val updated = VoiceServiceLifecycleCounters.record(read(prefs), event, wasRunning)
            // A task removal may be followed by immediate process death. The small,
            // bounded marker is committed synchronously so reopening can inspect it.
            prefs.edit()
                .putInt("foreground_ready", updated.foregroundReady)
                .putInt("recents_removed", updated.recentsRemoved)
                .putInt("recents_running", updated.recentsRemovedWhileRunning)
                .putInt("explicit_stops", updated.explicitStops)
                .putInt("destroyed", updated.destroyed)
                .putInt("foreground_rejected", updated.foregroundRejected)
                .putString("last_event", updated.lastEvent?.name)
                .commit()
        }
    }

    fun diagnostic(context: Context): String {
        if (!BuildConfig.APPLICATION_ID.endsWith(".lab")) return "lab-only"
        return synchronized(lock) {
            val snapshot = read(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
            "foreground_ready=${snapshot.foregroundReady} recents_removed=${snapshot.recentsRemoved}" +
                " recents_while_running=${snapshot.recentsRemovedWhileRunning}" +
                " explicit_stops=${snapshot.explicitStops} destroyed=${snapshot.destroyed}" +
                " foreground_rejected=${snapshot.foregroundRejected}" +
                " last_event=${snapshot.lastEvent?.name ?: "NONE"}"
        }
    }

    private fun read(prefs: SharedPreferences): VoiceServiceLifecycleCounters.Snapshot =
        VoiceServiceLifecycleCounters.Snapshot(
            foregroundReady = prefs.getInt("foreground_ready", 0),
            recentsRemoved = prefs.getInt("recents_removed", 0),
            recentsRemovedWhileRunning = prefs.getInt("recents_running", 0),
            explicitStops = prefs.getInt("explicit_stops", 0),
            destroyed = prefs.getInt("destroyed", 0),
            foregroundRejected = prefs.getInt("foreground_rejected", 0),
            lastEvent = prefs.getString("last_event", null)?.let { name ->
                VoiceServiceLifecycleCounters.Event.values().firstOrNull { it.name == name }
            }
        )
}
