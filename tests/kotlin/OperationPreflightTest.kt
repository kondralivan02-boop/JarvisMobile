package io.jarvis.mobile.tests

import io.jarvis.mobile.agent.OperationPreflight
import java.util.concurrent.CancellationException

fun main() {
    var count = 0
    val success = OperationPreflight.inspect({ true }) { count++; "bound-target" }
    check(success is OperationPreflight.Decision.Ready && success.value == "bound-target")
    check(count == 1)

    var invoked = false
    check(OperationPreflight.inspect({ false }) { invoked = true; "bad" } === OperationPreflight.Decision.Cancelled)
    check(!invoked)

    check(OperationPreflight.inspect<String>({ true }) { error("OPERATION_NO_WINDOW") } === OperationPreflight.Decision.Blocked)
    check(OperationPreflight.inspect<String>({ true }) { throw SecurityException("OPERATION_OWNER_DENIED") } === OperationPreflight.Decision.Blocked)
    check(OperationPreflight.inspect<String>({ true }) { throw CancellationException("STOP") } === OperationPreflight.Decision.Cancelled)

    var active = true
    check(OperationPreflight.inspect({ active }) { active = false; "stale" } === OperationPreflight.Decision.Cancelled)
    active = true
    check(OperationPreflight.inspect<String>({ active }) { active = false; error("OPERATION_WINDOW_CHANGED") } === OperationPreflight.Decision.Cancelled)

    val confirmation = OperationPreflight.inspect({ true }) { "fingerprint" to "Confirm action" }
    check(confirmation is OperationPreflight.Decision.Ready && confirmation.value == ("fingerprint" to "Confirm action"))

    val noPrivateData = OperationPreflight.inspect<String>({ true }) { throw IllegalStateException("sensitive name or screen text") }
    check(noPrivateData === OperationPreflight.Decision.Blocked)
    check(!noPrivateData.toString().contains("sensitive name or screen text"))

    var unexpectedRethrown = false
    try { OperationPreflight.inspect<String>({ true }) { throw IllegalArgumentException("unexpected") } }
    catch (_: IllegalArgumentException) { unexpectedRethrown = true }
    check(unexpectedRethrown)

    println("OPERATION PREFLIGHT JVM: PASS; assertions=12")
}
