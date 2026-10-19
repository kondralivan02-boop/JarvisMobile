package io.jarvis.mobile.agent.runtime.cognitive

/**
 * Stage C Lab-only gate: Continuity + structured meaning Candidate → owned
 * symbolic proposal. Closes the gap where GoalReasoningCore.propose could be
 * called on a typed candidate without a live task-ownership check.
 *
 * Does not call LocalBrain, TaskContext, AgentRuntime, OwnerGate or
 * ActionEngine. LIVE_INTEGRATION_ENABLED stays false. A returned plan is a
 * hypothesis only.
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
    ): Verdict {
        if (LIVE_INTEGRATION_ENABLED) return Verdict.Disabled
        val binding = owned.binding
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
        if (world.epoch != binding.identity.worldEpoch || world.epoch != live.worldEpoch) {
            return Verdict.Rejected(Rejection.WORLD_EPOCH_MISMATCH)
        }
        val proposal = GoalReasoningCore.propose(
            owned.goal, world, listOf(owned.capability), nowMs, maxSteps = MAX_STEPS
        )
        if (!binding.current(
                live.active,
                live.sessionGeneration,
                live.requestGeneration,
                live.cancellationEpoch,
                live.meaningRevision,
                live.worldEpoch
            )) {
            return Verdict.Rejected(Rejection.CANCELLED_DURING_REASONING)
        }
        return Verdict.OwnedProposal(
            binding = binding,
            proposal = proposal,
            shadowTaskId = owned.shadowTaskId,
            cognitiveTaskId = owned.cognitiveTaskId,
            meaningRevision = owned.meaningRevision
        )
    }
}
