package io.jarvis.mobile.agent.runtime.cognitive

fun main() {
    var checks = 0
    fun checkThat(value: Boolean, message: String) { check(value) { message }; checks++ }

    checkThat(!TaskOwnershipContract.LIVE_INTEGRATION_ENABLED, "owner contract stays Lab-only")
    val first = TaskOwnershipContract.issue(101, 202, 303, 4, 7, 1, 9)
    val second = TaskOwnershipContract.issue(101, 202, 303, 4, 7, 2, 10)
    checkThat(first.identity.ownerGeneration < second.identity.ownerGeneration,
        "owner generations are monotonic")
    checkThat(first.current(true, 4, 7, 1, 9), "current binding accepted")
    checkThat(!first.current(true, 4, 8, 1, 9), "cancellation invalidates binding")
    checkThat(!first.current(true, 4, 7, 2, 9), "clarification invalidates binding")
    checkThat(!first.current(true, 4, 7, 1, 10), "world replacement invalidates binding")
    checkThat(!first.current(false, 4, 7, 1, 9), "inactive task invalidates binding")
    checkThat(!first.authorityGranted && !first.deviceEffectVerified && !first.taskCompleted,
        "binding grants no execution or completion claim")
    checkThat(first.identity.shadowTaskId != first.identity.cognitiveTaskId &&
        first.identity.cognitiveTaskId != first.identity.ledgerTaskId,
        "task identifiers remain distinct")
    println("TASK_OWNERSHIP_CONTRACT_PASS checks=$checks android=NOT_RUN")
}
