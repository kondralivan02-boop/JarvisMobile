package io.jarvis.mobile.agent.runtime.cognitive

/**
 * Lab-only owner binding for one user task. It is a consistency envelope, not
 * authentication, permission, a planner, or an Android execution gate.
 */
object TaskOwnershipContract {
    const val LIVE_INTEGRATION_ENABLED: Boolean = false

    data class Identity(
        val shadowTaskId: Long,
        val cognitiveTaskId: Long,
        val ledgerTaskId: Long,
        val sessionGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val worldEpoch: Long,
        val ownerGeneration: Long
    ) {
        init {
            require(shadowTaskId > 0 && cognitiveTaskId > 0 && ledgerTaskId > 0)
            require(shadowTaskId != cognitiveTaskId && shadowTaskId != ledgerTaskId && cognitiveTaskId != ledgerTaskId)
            require(sessionGeneration >= 0 && cancellationEpoch >= 0 && meaningRevision > 0 && worldEpoch > 0)
            require(ownerGeneration > 0)
        }
    }

    class Binding internal constructor(val identity: Identity) {
        val authorityGranted: Boolean get() = false
        val deviceEffectVerified: Boolean get() = false
        val taskCompleted: Boolean get() = false

        fun current(
            active: Boolean,
            sessionGeneration: Long,
            cancellationEpoch: Long,
            meaningRevision: Long,
            worldEpoch: Long
        ): Boolean = active &&
            sessionGeneration == identity.sessionGeneration &&
            cancellationEpoch == identity.cancellationEpoch &&
            meaningRevision == identity.meaningRevision &&
            worldEpoch == identity.worldEpoch
    }

    private var nextOwnerGeneration = 0L

    @Synchronized
    fun issue(
        shadowTaskId: Long,
        cognitiveTaskId: Long,
        ledgerTaskId: Long,
        sessionGeneration: Long,
        cancellationEpoch: Long,
        meaningRevision: Long,
        worldEpoch: Long
    ): Binding {
        check(!LIVE_INTEGRATION_ENABLED) { "LIVE_INTEGRATION_DISABLED" }
        val generation = ++nextOwnerGeneration
        return Binding(Identity(shadowTaskId, cognitiveTaskId, ledgerTaskId,
            sessionGeneration, cancellationEpoch, meaningRevision, worldEpoch, generation))
    }
}
