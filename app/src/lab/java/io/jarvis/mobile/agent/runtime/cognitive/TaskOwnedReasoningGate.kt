package io.jarvis.mobile.agent.runtime.cognitive

/**
 * Stage C Lab-only gate: Continuity + structured meaning Candidate → owned
 * symbolic proposal. Closes the gap where GoalReasoningCore.propose could be
 * called on a typed candidate without a live task-ownership check.
 *
 * Does not call LocalBrain, TaskContext, AgentRuntime, OwnerGate or
 * ActionEngine. LIVE_INTEGRATION_ENABLED stays false. A returned plan is a
 * hypothesis only. [proposeIfOwned] and [acceptIfOwned] re-sample live state
 * so STOP/rebind/cancel during or after reasoning can still reject.
 */
object TaskOwnedReasoningGate {
    const val LIVE_INTEGRATION_ENABLED: Boolean = false
    private const val MAX_STEPS = 4

    data class LiveState(
        val active: Boolean,
        val sessionGeneration: Long,
        val requestGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val worldEpoch: Long
    )

    enum class Rejection {
        NON_USER_MEANING,
        ID_MISMATCH,
        WORLD_EPOCH_MISMATCH,
        STALE_OWNER,
        CANCELLED_DURING_REASONING,
        NO_OWNER
    }

    data class OwnedBinding(
        val binding: TaskOwnershipContract.Binding,
        val goal: GoalReasoningCore.Goal,
        val capability: GoalReasoningCore.Capability,
        val shadowTaskId: Long,
        val cognitiveTaskId: Long,
        val meaningRevision: Long
    ) {
        val authorityGranted: Boolean = false
        val deviceEffectVerified: Boolean = false
        val androidDispatched: Boolean = false
        val taskCompleted: Boolean = false
    }

    sealed interface BindVerdict {
        data object Disabled : BindVerdict
        data class Rejected(val reason: Rejection) : BindVerdict
        data class Bound(val owned: OwnedBinding) : BindVerdict
    }

    sealed interface Verdict {
        data object Disabled : Verdict
        data class Rejected(val reason: Rejection) : Verdict
        data class OwnedProposal(
            val binding: TaskOwnershipContract.Binding,
            val proposal: GoalReasoningCore.Proposal,
            val shadowTaskId: Long,
            val cognitiveTaskId: Long,
            val meaningRevision: Long
        ) : Verdict {
            val authorityGranted: Boolean = false
            val deviceEffectVerified: Boolean = false
            val androidDispatched: Boolean = false
            val taskCompleted: Boolean = false
        }
    }

    fun runtimeEntry(): Verdict = Verdict.Disabled

    /**
     * Issues the single live owner for this continuity + candidate pair.
     * Replaces any previous live owner. Does not propose and does not dispatch.
     */
    fun bindOwnership(
        continuity: TaskContinuityBridge.Verdict.Continuity,
        candidate: CognitiveVolumeMeaningPort.Verdict.Candidate
    ): BindVerdict {
        if (LIVE_INTEGRATION_ENABLED) return BindVerdict.Disabled
        if (continuity.meaningOrigin != TaskContinuityBridge.MeaningOrigin.USER_TURN) {
            return BindVerdict.Rejected(Rejection.NON_USER_MEANING)
        }
        if (candidate.shadowTaskId != continuity.shadow.taskId ||
            candidate.meaningRevision != continuity.shadow.meaningRevision) {
            return BindVerdict.Rejected(Rejection.ID_MISMATCH)
        }
        if (candidate.worldEpoch != continuity.cognitive.worldEpoch) {
            return BindVerdict.Rejected(Rejection.WORLD_EPOCH_MISMATCH)
        }
        val binding = TaskOwnershipContract.issue(
            shadowTaskId = continuity.shadow.taskId,
            cognitiveTaskId = continuity.cognitive.cognitiveTaskId,
            ledgerTaskId = continuity.cognitive.ledgerTaskId,
            sessionGeneration = continuity.cognitive.sessionGeneration,
            requestGeneration = continuity.shadow.requestGeneration,
            cancellationEpoch = continuity.cognitive.cancellationEpoch,
            meaningRevision = candidate.meaningRevision,
            worldEpoch = candidate.worldEpoch
        )
        return BindVerdict.Bound(OwnedBinding(
            binding = binding,
            goal = candidate.goal,
            capability = candidate.capability,
            shadowTaskId = candidate.shadowTaskId,
            cognitiveTaskId = continuity.cognitive.cognitiveTaskId,
            meaningRevision = candidate.meaningRevision
        ))
    }

    fun proposeIfOwned(
        owned: OwnedBinding,
        live: LiveState,
        world: GoalReasoningCore.World,
        nowMs: Long
    ): Verdict = proposeIfOwned(owned, { live }, world, nowMs)

    fun proposeIfOwned(
        owned: OwnedBinding,
        live: () -> LiveState,
        world: GoalReasoningCore.World,
        nowMs: Long
    ): Verdict {
        if (LIVE_INTEGRATION_ENABLED) return Verdict.Disabled
        val binding = owned.binding
        val before = live()
        val early = ownershipRejection(binding, before) ?: worldRejection(binding, before, world)
        if (early != null) return early
        val proposal = GoalReasoningCore.propose(
            owned.goal, world, listOf(owned.capability), nowMs, maxSteps = MAX_STEPS
        )
        val after = live()
        ownershipRejection(binding, after)?.let { rejected ->
            return if (rejected.reason == Rejection.STALE_OWNER ||
                rejected.reason == Rejection.NO_OWNER
            ) Verdict.Rejected(Rejection.CANCELLED_DURING_REASONING) else rejected
        }
        worldRejection(binding, after, world)?.let { return it }
        return Verdict.OwnedProposal(
            binding = binding,
            proposal = proposal,
            shadowTaskId = owned.shadowTaskId,
            cognitiveTaskId = owned.cognitiveTaskId,
            meaningRevision = owned.meaningRevision
        )
    }

    /**
     * Re-validates an already returned proposal against the live owner and
     * freshly sampled task state. Cancel, rebind, STOP and context changes
     * reject. Still grants no Android authority.
     */
    fun acceptIfOwned(
        proposal: Verdict.OwnedProposal,
        live: LiveState
    ): Verdict = acceptIfOwned(proposal) { live }

    fun acceptIfOwned(
        proposal: Verdict.OwnedProposal,
        live: () -> LiveState
    ): Verdict {
        if (LIVE_INTEGRATION_ENABLED) return Verdict.Disabled
        val state = live()
        return ownershipRejection(proposal.binding, state) ?: proposal
    }

    private fun ownershipRejection(
        binding: TaskOwnershipContract.Binding,
        live: LiveState
    ): Verdict.Rejected? {
        if (TaskOwnershipContract.liveOwner()?.identity?.ownerGeneration !=
            binding.identity.ownerGeneration) {
            return Verdict.Rejected(Rejection.NO_OWNER)
        }
        if (!binding.current(
                live.active,
                live.sessionGeneration,
                live.requestGeneration,
                live.cancellationEpoch,
                live.meaningRevision,
                live.worldEpoch
            )) {
            return Verdict.Rejected(Rejection.STALE_OWNER)
        }
        return null
    }

    private fun worldRejection(
        binding: TaskOwnershipContract.Binding,
        live: LiveState,
        world: GoalReasoningCore.World
    ): Verdict.Rejected? {
        if (world.epoch != binding.identity.worldEpoch || world.epoch != live.worldEpoch) {
            return Verdict.Rejected(Rejection.WORLD_EPOCH_MISMATCH)
        }
        return null
    }
}
