package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.AgentCommandCancellation
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Deterministic uninstall race; tests real observer against a paused host task slot. */
fun main() {
    var checks = 0
    fun verify(condition: Boolean, message: String) { check(condition) { message }; checks++ }

    data class Delivery(val text: String, val active: () -> Boolean)
    val deliveries = CopyOnWriteArrayList<Delivery>()
    val original = LocalBrainShadowObserver.Sink { text, _, active ->
        deliveries += Delivery(text, active)
    }
    LocalBrainShadowObserver.install(original)
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    TaskContext.pauseNextInvalidate(entered, release)
    val uninstaller = Thread({ LocalBrainShadowObserver.install(null) }, "shadow-uninstall")
    uninstaller.start()
    try {
        verify(entered.await(5, TimeUnit.SECONDS), "Uninstall did not reach invalidation gap")
        val epoch = AgentCommandCancellation.snapshot()
        LocalBrainShadowObserver.observe("in-flight", epoch) { true }
        verify(deliveries.size == 1, "Race did not admit a callback through old sink")
        verify(deliveries.single().active(), "Callback should be active before sink swap")
        release.countDown()
        uninstaller.join(5000)
        verify(!uninstaller.isAlive, "Uninstall thread leaked")
        verify(!LocalBrainShadowObserver.enabled(), "Sink remained installed")
        verify(!deliveries.single().active(), "Stale callback remains active after uninstall")
        LocalBrainShadowObserver.install(original)
        verify(!deliveries.single().active(), "Reinstall revived an obsolete callback")
        verify(!deliveries.single().text.isBlank(), "Callback evidence lost")
    } finally {
        release.countDown()
        uninstaller.join(5000)
        LocalBrainShadowObserver.install(null)
    }
    println("LOCALBRAIN SHADOW INSTALL RACE JVM: $checks/$checks PASS; Android=NOT_RUN")
}
