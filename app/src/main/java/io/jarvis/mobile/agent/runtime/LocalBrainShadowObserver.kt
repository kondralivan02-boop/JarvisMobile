package io.jarvis.mobile.agent.runtime

/** Optional bounded asynchronous observer; never supplies a routing or execution result. */
object LocalBrainShadowObserver {
    fun interface Sink {
        fun enqueue(text: String, task: TaskContext.Task, active: () -> Boolean)

        /**
         * Existing, voice-owned two-turn meaning: diagnostic inference only.
         * This hook MUST NOT advance, cancel, close or replace its TaskContext.
         */
        fun observeAcceptedMeaning(
            text: String, meaning: TaskContext.MeaningSnapshot, active: () -> Boolean
        ) = Unit
    }

    @Volatile private var sink: Sink? = null

    internal fun enabled(): Boolean = sink != null

    fun install(observer: Sink?) {
        TaskContext.invalidateAll()
        sink = observer
    }

    fun observe(text: String, epoch: Long, active: () -> Boolean) {
        val observer = sink ?: return
        if (text.isBlank() || text.length > 128 || epoch < 0L) return
        // A broken optional model must never change the existing command route.
        runCatching {
            val opened = TaskContext.begin(epoch)
            val callerActive = runCatching { active() }.getOrDefault(false)
            if (sink !== observer || !callerActive) {
                TaskContext.cancel(opened)
                return@runCatching
            }
            val queued = TaskContext.advance(opened, TaskContext.Stage.QUEUED) ?: return@runCatching
            if (sink !== observer) {
                TaskContext.cancel(queued)
                return@runCatching
            }
            val delivered = runCatching {
                observer.enqueue(text, queued) { TaskContext.isFresh(queued) && active() }
            }
            if (delivered.isFailure) TaskContext.cancel(queued)
        }
    }
    /**
     * Borrow the already-accepted voice meaning for a bounded shadow observation.
     * Unlike [observe], this never opens a new task, changes its stage or owns cleanup.
     * Stale callbacks, STOP and sink replacement fail closed.
     */
    fun observeAcceptedMeaning(text: String, meaning: TaskContext.MeaningSnapshot) {
        val observer = sink ?: return
        val token = meaning.token
        if (text.isBlank() || text.length > 128 ||
            meaning.meaning.downSteps == null ||
            meaning.meaning.conditions.isNotEmpty() || meaning.meaning.negations.isNotEmpty() ||
            meaning.meaning.order.isNotEmpty() || meaning.meaning.unsupported.isNotEmpty() ||
            meaning.turns.size != 2 ||
            meaning.turns.any { it.origin != TaskContext.Origin.USER_TURN }) return
        val active = {
            sink === observer &&
                TaskContext.meaning(token, token.epoch) == meaning
        }
        if (!active()) return
        // A broken optional model cannot replace an accepted meaning or change routing.
        runCatching { observer.observeAcceptedMeaning(text, meaning, active) }
    }

}
