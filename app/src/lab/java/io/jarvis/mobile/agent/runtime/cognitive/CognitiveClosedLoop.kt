package io.jarvis.mobile.agent.runtime.cognitive

/** Lab-only orchestration contract. Never wired to Android or ActionEngine. */
object CognitiveClosedLoop {
    const val LIVE_INTEGRATION_ENABLED = false
    private const val MAX_ATTEMPTS = 3

    data class Goal(val key: String, val value: String)
    data class Snapshot(val epoch: Long, val capturedAtMs: Long, val facts: Map<String, String>)
    data class Step(val id: String, val key: String, val predictedValue: String)
    data class Ticket(val taskId: Long, val cancellationEpoch: Long, val snapshotEpoch: Long, val stepId: String)
    enum class StopReason { CANCELLED, INVALID_SNAPSHOT, NO_PLAN, DENIED, EXECUTION_FAILED, BUDGET_EXHAUSTED }
    sealed interface Outcome {
        data class Observed(val attempts: Int, val finalEpoch: Long) : Outcome
        data class Stopped(val reason: StopReason, val attempts: Int) : Outcome
    }

    /**
     * An Android implementation MUST supply native observations and enforce its
     * existing permission/confirmation gate inside authorize AND execute.
     * Implementing this interface is not proof of provenance or authority.
     */
    interface Port {
        fun active(taskId: Long, cancellationEpoch: Long): Boolean
        fun observe(): Snapshot?
        fun propose(goal: Goal, snapshot: Snapshot): Step?
        fun authorize(ticket: Ticket, step: Step): Boolean
        fun execute(ticket: Ticket, step: Step): Boolean
    }

    /** Host-test entry only. No production caller or native dispatcher is connected. */
    fun simulate(taskId: Long, cancellationEpoch: Long, goal: Goal, port: Port): Outcome {
        if (taskId <= 0 || cancellationEpoch < 0 || goal.key.isBlank())
            return Outcome.Stopped(StopReason.INVALID_SNAPSHOT, 0)
        var previousEpoch = 0L
        var attempts = 0
        while (true) {
            if (!port.active(taskId, cancellationEpoch)) return Outcome.Stopped(StopReason.CANCELLED, attempts)
            val snapshot = port.observe() ?: return Outcome.Stopped(StopReason.INVALID_SNAPSHOT, attempts)
            if (snapshot.epoch <= previousEpoch || snapshot.capturedAtMs < 0 ||
                snapshot.facts.keys.any(String::isBlank))
                return Outcome.Stopped(StopReason.INVALID_SNAPSHOT, attempts)
            previousEpoch = snapshot.epoch
            if (!port.active(taskId, cancellationEpoch)) return Outcome.Stopped(StopReason.CANCELLED, attempts)
            if (snapshot.facts[goal.key] == goal.value) return Outcome.Observed(attempts, snapshot.epoch)
            if (attempts == MAX_ATTEMPTS) return Outcome.Stopped(StopReason.BUDGET_EXHAUSTED, attempts)
            val step = port.propose(goal, snapshot) ?: return Outcome.Stopped(StopReason.NO_PLAN, attempts)
            if (step.id.isBlank() || step.key != goal.key || step.predictedValue != goal.value)
                return Outcome.Stopped(StopReason.NO_PLAN, attempts)
            if (!port.active(taskId, cancellationEpoch)) return Outcome.Stopped(StopReason.CANCELLED, attempts)
            val ticket = Ticket(taskId, cancellationEpoch, snapshot.epoch, step.id)
            if (!port.authorize(ticket, step)) return Outcome.Stopped(StopReason.DENIED, attempts)
            if (!port.active(taskId, cancellationEpoch)) return Outcome.Stopped(StopReason.CANCELLED, attempts)
            attempts++
            if (!port.execute(ticket, step)) return Outcome.Stopped(StopReason.EXECUTION_FAILED, attempts)
            // Dispatch and predicted effects are not evidence of device success.
            // A strictly newer independent snapshot is required on every loop.
        }
    }
}
