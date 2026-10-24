package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.AgentCommandCancellation

/** Optional bounded asynchronous observer; never supplies a routing or execution result. */
object LocalBrainShadowObserver {
    fun interface Sink {
        fun enqueue(text: String, task: TaskContext.Task, active: () -> Boolean)
    }

    @Volatile private var sink: Sink? = null
    private val installLock = Any()

    internal fun enabled(): Boolean = sink != null

    fun install(observer: Sink?) = synchronized(installLock) {
        TaskContext.invalidateAll()
        sink = observer
    }

    fun observe(text: String, epoch: Long, active: () -> Boolean) {
        val observer = sink ?: return
        if (text.isBlank() || text.length > 128 || epoch < 0L) return
        // A replayed STOP epoch must not evict the newer task before rejection.
        if (!AgentCommandCancellation.isActive(epoch)) return
        // A broken optional model must never change the existing command route.
        runCatching {
            val opened = TaskContext.beginIfActive(epoch) ?: return@runCatching
            val callerActive = runCatching { active() }.getOrDefault(false)
            if (sink !== observer || !callerActive || !AgentCommandCancellation.isActive(epoch)) {
                TaskContext.cancel(opened)
                return@runCatching
            }
            val queued = TaskContext.advance(opened, TaskContext.Stage.QUEUED) ?: return@runCatching
            if (sink !== observer || !AgentCommandCancellation.isActive(epoch)) {
                TaskContext.cancel(queued)
                return@runCatching
            }
            val delivered = runCatching {
                observer.enqueue(text, queued) {
                    sink === observer && AgentCommandCancellation.isActive(epoch) &&
                        TaskContext.isFresh(queued) && active()
                }
            }
            if (delivered.isFailure) TaskContext.cancel(queued)
        }
    }
}
