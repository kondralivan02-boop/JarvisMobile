package io.jarvis.mobile.lab.speech

import io.jarvis.mobile.hearing.HearingEngine
import io.jarvis.mobile.hearing.HearingBackend
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

/** Real HearingEngine; fake native loader blocked by a latch, not a fake release callback. */
fun main() {
    val control = Executors.newSingleThreadExecutor()
    val q = SpeechDispatch { control.execute(it) }
    val entered = CountDownLatch(1); val unblock = CountDownLatch(1)
    val nativeDisposed = CountDownLatch(1); val released = CountDownLatch(1)
    val cancelProcessed = CountDownLatch(1)
    var loaded = 0
    val asr = HearingSpeechAsr(q) { HearingEngine(
        { error("capture after cancellation") },
        {
            loaded++; entered.countDown(); check(unblock.await(5, TimeUnit.SECONDS))
            object : HearingBackend {
                override fun begin() = Unit
                override fun accept(frame: ShortArray): ShortArray? = null
                override fun decode(segment: ShortArray) = ""
                override fun reset() = Unit
                override fun close() { nativeDisposed.countDown() }
            }
        }) }
    try {
        val task = asr.create()
        task.start { error("cancelled task must not advance coordinator") }
        check(entered.await(5, TimeUnit.SECONDS))
        task.cancel { released.countDown() }
        q.post { cancelProcessed.countDown() }
        check(cancelProcessed.await(5, TimeUnit.SECONDS))
        check(released.count == 1L && nativeDisposed.count == 1L)
        println("PASS ASR adapter does not acknowledge early cancelled Result")
        unblock.countDown()
        check(released.await(5, TimeUnit.SECONDS))
        check(nativeDisposed.count == 0L)
        println("PASS ASR adapter acknowledges only after abandoned native loader disposal")
        check(loaded == 1)
        asr.close()
        val closed = CountDownLatch(1); q.post { closed.countDown() }
        check(closed.await(5, TimeUnit.SECONDS))
        println("HEARING SPEECH ADAPTER: 2/2 PASS")
    } finally { unblock.countDown(); asr.close(); control.shutdown() }
}
