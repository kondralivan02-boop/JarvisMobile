package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Process-local identity for one experimental shadow task.
 *
 * This is not a second runtime, dispatcher, executor, or permission store.
 * [Task.taskId] is a stable positive id for a single request. It is distinct
 * from [Task.cancellationEpoch] (the captured STOP generation) and from
 * [Task.requestGeneration] (the freshness token that rejects stale callbacks).
 * Neither value is an Android observation or capture number.
 *
 * Nothing here is written to disk. After the process ends there is no ledger
 * that can turn a remembered taskId back into authority. [Task.authorityGranted]
 * is always false; this type cannot authorize Android work.
 *
 * Production entry: [LocalBrainShadowObserver], called only from
 * [AgentRuntime.matchLocal]. A missing shadow sink allocates no task.
 */
object TaskContext {
    enum class Stage { OPENED, QUEUED, INSPECTING, PUBLISHED, CANCELLED, CLOSED }

    data class Task(
        val taskId: Long,
        val cancellationEpoch: Long,
        val requestGeneration: Long,
        val stage: Stage
    ) {
        /** A shadow id is never an execution permit. There is no setter. */
        val authorityGranted: Boolean get() = false

        init {
            require(taskId > 0L) { "INVALID_TASK_ID" }
            require(cancellationEpoch >= 0L) { "INVALID_CANCELLATION_EPOCH" }
            require(requestGeneration > 0L) { "INVALID_REQUEST_GENERATION" }
        }
    }

    private data class Slot(val generation: Long, val task: Task?)

    private val ids = AtomicLong(0L)
    private val slot = AtomicReference(Slot(0L, null))

    /** Opens one shadow task and supersedes any previous in-process task. */
    fun begin(cancellationEpoch: Long): Task {
        require(cancellationEpoch >= 0L) { "INVALID_CANCELLATION_EPOCH" }
        while (true) {
            val current = slot.get()
            val task = Task(
                taskId = ids.incrementAndGet(),
                cancellationEpoch = cancellationEpoch,
                requestGeneration = current.generation + 1L,
                stage = Stage.OPENED
            )
            if (slot.compareAndSet(current, Slot(task.requestGeneration, task))) return task
        }
    }

    /**
     * Moves the same task to the next non-terminal stage.
     * Returns null when the callback is stale or the transition is illegal.
     * The taskId does not change.
     */
    fun advance(task: Task, to: Stage): Task? {
        val from = when (to) {
            Stage.QUEUED -> Stage.OPENED
            Stage.INSPECTING -> Stage.QUEUED
            else -> return null
        }
        if (task.stage != from) return null
        return cas(task, to) { it.stage == from }
    }

    /**
     * Accepts one in-process inspection result for this task only.
     * A stale generation, a replaced task, or a different cancellation epoch
     * publishes nothing. The returned task still grants no Android authority.
     */
    fun publish(task: Task, currentEpoch: Long): Task? {
        if (task.stage != Stage.INSPECTING || currentEpoch != task.cancellationEpoch) {
            if (currentEpoch != task.cancellationEpoch) cancel(task)
            return null
        }
        return cas(task, Stage.PUBLISHED) { it.stage == Stage.INSPECTING }
    }

    /** STOP / caller cancellation. Does not record a permission. */
    fun cancel(task: Task) {
        cas(task, Stage.CANCELLED) { it.stage != Stage.CLOSED && it.stage != Stage.CANCELLED }
    }

    /** Normal cleanup of the single live shadow task. Does not record a permission. */
    fun close(task: Task) {
        cas(task, Stage.CLOSED) { it.stage != Stage.CLOSED && it.stage != Stage.CANCELLED }
    }

    /** Drops the live task. Used when shadow mode turns off or the sink is replaced. */
    fun invalidateAll() {
        while (true) {
            val current = slot.get()
            if (slot.compareAndSet(current, Slot(current.generation + 1L, null))) return
        }
    }

    fun current(): Task? = slot.get().task

    /** Same id and request generation, and not yet cancelled or closed. */
    fun isFresh(task: Task): Boolean {
        val current = slot.get()
        val live = current.task ?: return false
        return current.generation == task.requestGeneration &&
            live.taskId == task.taskId &&
            live.requestGeneration == task.requestGeneration &&
            live.stage != Stage.CANCELLED &&
            live.stage != Stage.CLOSED
    }

    /** No taskId, including one from a previous process, restores Android authority. */
    fun authorityFor(@Suppress("UNUSED_PARAMETER") taskId: Long): Boolean = false

    private fun cas(task: Task, to: Stage, accept: (Task) -> Boolean): Task? {
        while (true) {
            val current = slot.get()
            val live = current.task ?: return null
            if (current.generation != task.requestGeneration ||
                live.taskId != task.taskId ||
                live.requestGeneration != task.requestGeneration ||
                !accept(live)
            ) return null
            val next = live.copy(stage = to)
            if (slot.compareAndSet(current, Slot(current.generation, next))) return next
        }
    }
}
