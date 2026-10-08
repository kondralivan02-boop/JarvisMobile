package io.jarvis.mobile.tests

import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.voice.VoiceStopPhrases
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

fun main() {
    val stops = listOf(
        "Стоп", "  Джарвис, стоп!", "остановить", "СТОП, Джарвис",
        "Отмена", "Отмени", "Прекрати", "Jarvis Stop", "cancel"
    )
    val ordinary = listOf(
        "открой календарь", "джарвис открой календарь",
        "не надо останавливаться", "отмена встречи завтра",
        "остановить музыку потом"
    )
    check(stops.all(VoiceStopPhrases::matches)) { "Stop phrase was rejected" }
    check(ordinary.none(VoiceStopPhrases::matches)) { "Ordinary phrase caused cancellation" }

    val initial = AgentCommandCancellation.snapshot()
    check(AgentCommandCancellation.isActive(initial))
    AgentCommandCancellation.cancel()
    check(!AgentCommandCancellation.isActive(initial))
    val fresh = AgentCommandCancellation.snapshot()
    check(AgentCommandCancellation.isActive(fresh))

    // Deterministically stop a fake multi-action executor between actions.
    val firstDispatched = CountDownLatch(1)
    val releaseSecond = CountDownLatch(1)
    val actions = AtomicInteger(0)
    val worker = Thread {
        val token = AgentCommandCancellation.snapshot()
        if (AgentCommandCancellation.isActive(token)) {
            actions.incrementAndGet()
            firstDispatched.countDown()
        }
        check(releaseSecond.await(2, TimeUnit.SECONDS))
        if (AgentCommandCancellation.isActive(token)) actions.incrementAndGet()
    }
    worker.start()
    check(firstDispatched.await(2, TimeUnit.SECONDS))
    AgentCommandCancellation.cancel()
    releaseSecond.countDown()
    worker.join(2_000L)
    check(!worker.isAlive)
    check(actions.get() == 1) { "Second action executed after cancellation" }

    // Cancellation while a simulated network operation is in flight.
    val enteredNetwork = CountDownLatch(1)
    val releaseNetwork = CountDownLatch(1)
    val afterNetwork = AtomicInteger(0)
    val networkWorker = Thread {
        val token = AgentCommandCancellation.snapshot()
        enteredNetwork.countDown()
        check(releaseNetwork.await(2, TimeUnit.SECONDS))
        if (AgentCommandCancellation.isActive(token)) afterNetwork.incrementAndGet()
    }
    networkWorker.start()
    check(enteredNetwork.await(2, TimeUnit.SECONDS))
    AgentCommandCancellation.cancel()
    releaseNetwork.countDown()
    networkWorker.join(2_000L)
    check(!networkWorker.isAlive)
    check(afterNetwork.get() == 0) { "Network response triggered a post-cancel action" }

    println("VOICE CANCELLATION JVM: PASS; stop=${stops.size}; normal=${ordinary.size}; cancellation scenarios=2")
}
