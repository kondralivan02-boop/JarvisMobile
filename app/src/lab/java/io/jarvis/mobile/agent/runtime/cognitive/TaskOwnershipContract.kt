package io.jarvis.mobile.agent.runtime.cognitive

/**
 * Lab-only owner binding for one user task. It is a consistency envelope, not
 * authentication, permission, a planner, or an Android execution gate.
 *
 * At most one binding is live in-process. Re-issue supersedes the previous
 * owner. STOP/cancel drops the live slot. Model, CELL and reasoning results
 * still grant no Android authority.
 *
 * [restart] clears the live slot but never rewinds [Identity.ownerGeneration],
 * so a stale Binding object cannot revive by generation reuse. Live ownership
 * is compared by object identity, not by generation number alone.
 */
object TaskOwnershipContract {
    const val LIVE_INTEGRATION_ENABLED: Boolean = false

    data class Identity(
        val shadowTaskId: Long,
        val cognitiveTaskId: Long,
        val ledgerTaskId: Long,
        val sessionGeneration: Long,
        /** TaskContext freshness token. Distinct from sessionGeneration. */
        val requestGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val worldEpoch: Long,
        val ownerGeneration: Long
    ) {
        init {
            require(shadowTaskId > 0 && cognitiveTaskId > 0 && ledgerTaskId > 0)
            require(shadowTaskId != cognitiveTaskId && shadowTaskId != ledgerTaskId &&
                cognitiveTaskId != ledgerTaskId)
            require(sessionGeneration >= 0 && requestGeneration > 0 &&
                cancellationEpoch >= 0 && meaningRevision > 0 && worldEpoch > 0)
            require(ownerGeneration > 0)
        }
    }

    class Binding private constructor(val identity: Identity) {
        val authorityGranted: Boolean get() = false
        val deviceEffectVerified: Boolean get() = false
        val taskCompleted: Boolean get() = false
        val androidDispatched: Boolean get() = false

        /**
         * True only while this exact binding instance is the live owner and the
         * caller-supplied live fields still match the frozen identity.
         */
        fun current(
            active: Boolean,
            sessionGeneration: Long,
            requestGeneration: Long,
            cancellationEpoch: Long,
            meaningRevision: Long,
            worldEpoch: Long
        ): Boolean {
            val live = liveOwner() ?: return false
            return live === this &&
                active &&
                sessionGeneration == identity.sessionGeneration &&
                requestGeneration == identity.requestGeneration &&
                cancellationEpoch == identity.cancellationEpoch &&
                meaningRevision == identity.meaningRevision &&
                worldEpoch == identity.worldEpoch
        }

        companion object {
            internal fun create(identity: Identity): Binding = Binding(identity)
        }
    }

    private var nextOwnerGeneration = 0L
    private var live: Binding? = null

    @Synchronized
    fun liveOwner(): Binding? = live

    @Synchronized
    fun issue(
        shadowTaskId: Long,
        cognitiveTaskId: Long,
        ledgerTaskId: Long,
        sessionGeneration: Long,
        requestGeneration: Long,
        cancellationEpoch: Long,
        meaningRevision: Long,
        worldEpoch: Long
    ): Binding {
        check(!LIVE_INTEGRATION_ENABLED) { "LIVE_INTEGRATION_DISABLED" }
        val generation = ++nextOwnerGeneration
        val binding = Binding.create(Identity(
            shadowTaskId, cognitiveTaskId, ledgerTaskId,
            sessionGeneration, requestGeneration, cancellationEpoch,
            meaningRevision, worldEpoch, generation
        ))
        // Supersede any previous live owner. Two concurrent owners are not allowed.
        live = binding
        return binding
    }

    /** STOP / caller cancellation of the live owner. Grants no permission. */
    @Synchronized
    fun cancel(binding: Binding) {
        if (live === binding) {
            live = null
        }
    }

    /**
     * Process/test reset of the live slot. Restores no authority.
     * Does not rewind ownerGeneration: stale Binding objects must stay dead.
     */
    @Synchronized
    fun restart() {
        live = null
    }
}
