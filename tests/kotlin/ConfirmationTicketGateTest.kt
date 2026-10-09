package io.jarvis.mobile.agent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

fun main() {
    var checks = 0
    fun verify(name: String, condition: Boolean) {
        check(condition) { "FAIL: $name" }
        checks++
    }

    ConfirmationTicketGate.resetForTest()
    val first = ConfirmationTicketGate.issue(Action.Home)
    verify("fresh ticket accepted", ConfirmationTicketGate.consume(first, Action.Home))
    verify("ticket is single use", !ConfirmationTicketGate.consume(first, Action.Home))
    verify("null ticket rejected", !ConfirmationTicketGate.consume(null, Action.Home))

    val wrongAction = ConfirmationTicketGate.issue(Action.SetFlashlight(true))
    verify("different action rejected", !ConfirmationTicketGate.consume(wrongAction, Action.Home))
    verify("wrong action cannot consume valid ticket", ConfirmationTicketGate.consume(wrongAction, Action.SetFlashlight(true)))

    val old = ConfirmationTicketGate.issue(Action.Back)
    val replacement = ConfirmationTicketGate.issue(Action.Home)
    verify("replaced ticket rejected", !ConfirmationTicketGate.consume(old, Action.Back))
    ConfirmationTicketGate.discard(old)
    verify("old ticket discard cannot erase new ticket", ConfirmationTicketGate.consume(replacement, Action.Home))

    val cancelled = ConfirmationTicketGate.issue(Action.SetFlashlight(false))
    AgentCommandCancellation.cancel()
    verify("process-wide cancel revokes pending ticket", !ConfirmationTicketGate.consume(cancelled, Action.SetFlashlight(false)))

    val postCancel = ConfirmationTicketGate.issue(Action.Notifications)
    verify("new ticket after cancel is valid", ConfirmationTicketGate.consume(postCancel, Action.Notifications))

    val explicitlyDiscarded = ConfirmationTicketGate.issue(Action.Recents)
    ConfirmationTicketGate.discard(explicitlyDiscarded)
    verify("explicit cancel invalidates ticket", !ConfirmationTicketGate.consume(explicitlyDiscarded, Action.Recents))

    val mismatched = ConfirmationTicketGate.issue(Action.SetFlashlight(true))
    verify("opposite flashlight value denied", !ConfirmationTicketGate.consume(mismatched, Action.SetFlashlight(false)))
    verify("correct flashlight value accepted", ConfirmationTicketGate.consume(mismatched, Action.SetFlashlight(true)))

    val ticket = ConfirmationTicketGate.issue(Action.Home)
    val gate = CountDownLatch(1)
    val successes = AtomicInteger(0)
    val ready = CountDownLatch(16)
    val threads = (0 until 16).map {
        Thread {
            ready.countDown()
            gate.await()
            if (ConfirmationTicketGate.consume(ticket, Action.Home)) successes.incrementAndGet()
        }.also { it.start() }
    }
    ready.await()
    gate.countDown()
    threads.forEach(Thread::join)
    verify("concurrent confirmation consumes only once", successes.get() == 1)

    val stale = ConfirmationTicketGate.issue(Action.Home)
    val next = ConfirmationTicketGate.issue(Action.Back)
    AgentCommandCancellation.cancel()
    verify("cancellation invalidates older and newer tickets", !ConfirmationTicketGate.consume(stale, Action.Home))
    verify("cancellation invalidates latest ticket", !ConfirmationTicketGate.consume(next, Action.Back))

    val invalidated = ConfirmationTicketGate.issue(Action.Home)
    ConfirmationTicketGate.invalidateAll()
    verify("explicit invalidation drops ticket", !ConfirmationTicketGate.consume(invalidated, Action.Home))

    val active = ConfirmationTicketGate.issue(Action.Home)
    val foreign = ConfirmationTicketGate.Ticket(active.id, active.cancellationEpoch + 1L)
    verify("forged epoch rejected", !ConfirmationTicketGate.consume(foreign, Action.Home))
    verify("invalid ticket attempt does not consume actual", ConfirmationTicketGate.consume(active, Action.Home))

    println("ConfirmationTicketGate: $checks/$checks PASS")
}
