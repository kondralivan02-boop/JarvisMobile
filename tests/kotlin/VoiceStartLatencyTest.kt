import io.jarvis.mobile.voice.VoiceStartLatency

fun main() {
    check(!VoiceStartLatency.hasReadySample())
    check(VoiceStartLatency.diagnostic() == "no startup sample")
    VoiceStartLatency.requested()
    check(!VoiceStartLatency.hasReadySample())
    check(VoiceStartLatency.diagnostic().contains("tap_to_listen_ready_ms=pending"))
    VoiceStartLatency.serviceStarted()
    val beforeReady = VoiceStartLatency.diagnostic()
    check(beforeReady.contains("tap_to_service_ms="))
    check(!beforeReady.contains("tap_to_service_ms=pending"))
    VoiceStartLatency.listeningReady()
    check(VoiceStartLatency.hasReadySample())
    check(!VoiceStartLatency.diagnostic().contains("tap_to_listen_ready_ms=pending"))
    val firstResult = VoiceStartLatency.diagnostic()
    VoiceStartLatency.listeningReady()
    check(VoiceStartLatency.diagnostic() == firstResult)
    VoiceStartLatency.requested()
    check(!VoiceStartLatency.hasReadySample())
    check(VoiceStartLatency.diagnostic().contains("tap_to_service_ms=pending"))
    println("VOICE STARTUP TIMING JVM: PASS; assertions=11")
}
