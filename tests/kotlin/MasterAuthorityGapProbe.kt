package io.jarvis.mobile.agent

/** Negative contract probe only. It does not perform Android actions. */
fun main() {
    val action = Action.ClickViewId("org.example:id/primary")
    val epoch = AgentCommandCancellation.snapshot()
    val ticket = checkNotNull(ConfirmationTicketGate.issue(action, epoch, "Synthetic UI confirmation"))
    // Actual confirmation API has no argument for a changed window/package or
    // resolved recipient. Reusing the selector is still accepted by that API.
    val acceptedWithoutContext = ConfirmationTicketGate.consume(ticket, action)
    if (acceptedWithoutContext) {
        println("BLOCKED MASTER B: existing ticket accepts action equality without a window/recipient binding")
        println("HOST CONTRACT ONLY: no Android side effect attempted; downstream policy/device behavior not simulated")
        kotlin.system.exitProcess(2)
    }
    error("Unexpected probe behavior: inspect the changed confirmation contract before claiming master acceptance")
}
