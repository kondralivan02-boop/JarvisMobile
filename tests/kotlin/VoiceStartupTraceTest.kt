package io.jarvis.mobile.tests

import io.jarvis.mobile.voice.VoiceStartupTrace
import io.jarvis.mobile.voice.VoiceStartupTrace.Stage

fun main() {
    var assertions = 0
    fun verify(ok: Boolean) { check(ok); assertions++ }
    VoiceStartupTrace.begin(1_000_000_000L)
    verify(!VoiceStartupTrace.isListeningReady())
    verify(VoiceStartupTrace.diagnostic().contains("tap_to_listening_ms=pending"))
    VoiceStartupTrace.mark(Stage.SERVICE_CREATED, 1_200_000_000L)
    VoiceStartupTrace.mark(Stage.LISTEN_REQUESTED, 1_350_000_000L)
    VoiceStartupTrace.mark(Stage.MODEL_READY, 5_100_000_000L)
    verify(!VoiceStartupTrace.isListeningReady())
    VoiceStartupTrace.mark(Stage.MICROPHONE_STARTED, 5_200_000_000L)
    verify(!VoiceStartupTrace.isListeningReady())
    VoiceStartupTrace.mark(Stage.FIRST_PCM, 5_210_000_000L)
    verify(VoiceStartupTrace.isListeningReady())
    verify(VoiceStartupTrace.diagnostic().contains("tap_to_listening_ms=4210"))
    verify(VoiceStartupTrace.diagnostic().contains("model_ready_ms=4100"))
    VoiceStartupTrace.mark(Stage.FIRST_PCM, 6_500_000_000L)
    verify(VoiceStartupTrace.diagnostic().contains("first_pcm_ms=4210"))
    VoiceStartupTrace.begin(8_000_000_000L)
    verify(!VoiceStartupTrace.isListeningReady())
    verify(!VoiceStartupTrace.diagnostic().contains("model_ready_ms="))
    VoiceStartupTrace.mark(Stage.SYSTEM_READY, 8_850_000_000L)
    verify(VoiceStartupTrace.isListeningReady())
    verify(VoiceStartupTrace.diagnostic().contains("tap_to_listening_ms=850"))
    val report = VoiceStartupTrace.diagnostic()
    verify(!report.contains("Джарвис") && !report.contains("token") && !report.contains("owner"))
    println("VOICE STARTUP TRACE JVM: PASS; assertions=$assertions")
}
