import io.jarvis.mobile.hearing.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private fun await(latch: CountDownLatch) = check(latch.await(3, TimeUnit.SECONDS))
private class FakeBackend(private val released: CountDownLatch? = null) : HearingBackend {
    override fun begin() {}
    override fun accept(frame: ShortArray): ShortArray? = null
    override fun decode(segment: ShortArray) = ""
    override fun reset() {}
    override fun close() { released?.countDown() }
}

fun main() {
    val loads = AtomicInteger(0)
    val entered = CountDownLatch(1)
    val allowLoad = CountDownLatch(1)
    val warm = FakeBackend()
    val time = System.nanoTime()
    HearingBackendWarmup.prewarm {
        loads.incrementAndGet()
        entered.countDown()
        allowLoad.await()
        warm
    }
    check((System.nanoTime() - time) / 1_000_000 < 500) { "Warmup must not block the UI caller" }
    await(entered)
    HearingBackendWarmup.prewarm { error("duplicate native model") }
    val obtained = CountDownLatch(1)
    var actual: HearingBackend? = null
    val taker = Thread {
        actual = HearingBackendWarmup.takeOrCreate { error("unexpected fallback factory") }
        obtained.countDown()
    }
    taker.start()
    allowLoad.countDown()
    await(obtained)
    check(actual === warm && loads.get() == 1) { "In-flight backend ownership must transfer once" }

    val second = HearingBackendWarmup.takeOrCreate { loads.incrementAndGet(); FakeBackend() }
    check(second !== warm && loads.get() == 2) { "Claimed model may not be reused" }

    val released = CountDownLatch(1)
    HearingBackendWarmup.prewarm { FakeBackend(released) }
    // No microphone is ever requested by the warmup API; this is only a fake decoder.
    // The idle-release test uses a bounded wait rather than waiting for production TTL.
    // Subsequent prewarm calls are idempotent while a cached decoder remains unused.
    HearingBackendWarmup.prewarm { error("duplicate idle warmup") }
    HearingBackendWarmup.releaseIdle()
    await(released)
    println("HEARING WARMUP JVM: PASS; model ownership, no UI blocking, cache reuse prevention, idle release")
}
