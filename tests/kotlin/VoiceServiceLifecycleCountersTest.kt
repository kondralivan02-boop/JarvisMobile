package io.jarvis.mobile.voice

fun main() {
    var assertions = 0
    fun verify(value: Boolean, name: String) { check(value) { name }; assertions++ }
    var state = VoiceServiceLifecycleCounters.Snapshot()
    verify(state.foregroundReady == 0 && state.lastEvent == null, "No assumed service on start")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.FOREGROUND_READY)
    verify(state.foregroundReady == 1 && state.lastEvent == VoiceServiceLifecycleCounters.Event.FOREGROUND_READY, "Foreground only after success")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.RECENTS_REMOVED, wasRunning = true)
    verify(state.recentsRemoved == 1, "Recents swipe recorded")
    verify(state.recentsRemovedWhileRunning == 1, "Swipe records whether service was running")
    verify(state.explicitStops == 0, "Recents swipe is not STOP")
    verify(state.destroyed == 0, "Recents swipe is not an observed destruction")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.SERVICE_DESTROYED)
    verify(state.destroyed == 1, "Service destroy recorded separately")
    verify(state.explicitStops == 0, "Destroy does not invent user STOP")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.FOREGROUND_READY)
    verify(state.foregroundReady == 2, "Reopen/foreground restart discernible")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.RECENTS_REMOVED, wasRunning = false)
    verify(state.recentsRemoved == 2 && state.recentsRemovedWhileRunning == 1, "Stopped service not counted running")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.EXPLICIT_STOP)
    verify(state.explicitStops == 1, "Explicit STOP distinct from recents removal")
    state = VoiceServiceLifecycleCounters.record(state, VoiceServiceLifecycleCounters.Event.FOREGROUND_REJECTED)
    verify(state.foregroundRejected == 1, "Platform foreground rejection separate")
    verify(state.lastEvent == VoiceServiceLifecycleCounters.Event.FOREGROUND_REJECTED, "Latest event reflects failure")
    val max = VoiceServiceLifecycleCounters.Snapshot(foregroundReady = 9999, recentsRemoved = 9999, recentsRemovedWhileRunning = 9999,
        explicitStops = 9999, destroyed = 9999, foregroundRejected = 9999)
    for (event in VoiceServiceLifecycleCounters.Event.values()) {
        val after = VoiceServiceLifecycleCounters.record(max, event, wasRunning = true)
        verify(after.foregroundReady == 9999 && after.recentsRemoved == 9999 &&
            after.recentsRemovedWhileRunning == 9999 && after.explicitStops == 9999 &&
            after.destroyed == 9999 && after.foregroundRejected == 9999, "Saturated counter for $event")
    }
    verify(state.lastEvent?.name == "FOREGROUND_REJECTED", "Only fixed enum names; no speech or identity")
    println("VOICE SERVICE RECENTS COUNTERS JVM: PASS; assertions=$assertions")
}
