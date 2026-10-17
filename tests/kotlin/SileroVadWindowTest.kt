package io.jarvis.mobile.hearing

fun main() {
    var checks = 0
    fun verify(ok: Boolean, label: String) { check(ok) { label }; checks++ }
    val prior = FloatArray(64) { (it + 1) / 100f }
    val first = ShortArray(512) { (it - 255).toShort() }
    val window = SileroVadWindow.prepare(first, prior)
    verify(window.size == 576, "576-sample Silero window")
    verify(window.copyOfRange(0, 64).contentEquals(prior), "previous 64 samples retained")
    verify((0..511).all { window[it + 64] == first[it] / 32768f }, "all actual 512 samples copied")
    SileroVadWindow.advance(window, prior)
    verify((0..63).all { prior[it] == first[it + 448] / 32768f }, "new context exactly last 64 samples")
    val second = ShortArray(512) { 8192 }
    val next = SileroVadWindow.prepare(second, prior)
    verify(next.copyOfRange(0, 64).contentEquals(prior), "next window uses retained voice context")
    verify(next.drop(64).all { it == .25f }, "next window contains 512 new samples")

    for (bad in listOf(0, 1, 511, 513, 1024)) {
        val before = prior.copyOf()
        val error = runCatching { SileroVadWindow.prepare(ShortArray(bad), prior) }.exceptionOrNull()
        verify(error is IllegalArgumentException, "reject malformed frame of size $bad")
        verify(prior.contentEquals(before), "invalid size $bad never modifies VAD context")
    }
    val invalidContext = FloatArray(63)
    verify(runCatching { SileroVadWindow.prepare(first, invalidContext) }.isFailure,
        "context size must be 64")
    verify(runCatching { SileroVadWindow.advance(FloatArray(575), prior) }.isFailure,
        "invalid rolling window refused")
    verify(runCatching { SileroVadWindow.advance(window, invalidContext) }.isFailure,
        "context copy cannot have invalid size")
    println("SILERO VAD FRAME CONTRACT JVM: PASS; assertions=$checks")
}
