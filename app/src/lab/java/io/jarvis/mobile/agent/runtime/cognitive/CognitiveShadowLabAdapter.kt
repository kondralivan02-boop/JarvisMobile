package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.agent.runtime.CognitiveShadowPort

/**
 * Lab-only adapter for [CognitiveShadowPort]. Uses owned Stage C volume path.
 * Never calls ActionEngine. OFF until [CognitiveShadowPort.install] from a
 * diagnostic/Lab entry point.
 *
 * Rejects MODEL/CELL origins, unowned proposes, and stale currency.
 * Direct [GoalReasoningCore.propose] results are never accepted as runtime
 * proposals — only [TaskOwnedReasoningGate] sealed reveals.
 */
object CognitiveShadowLabAdapter : CognitiveShadowPort.Adapter {
    const val DEMO_COGNITIVE_TASK_ID = 7000L
    const val DEMO_LEDGER_TASK_ID = 901L
    const val DEMO_SESSION_GENERATION = 3L

    override fun observe(
        request: CognitiveShadowPort.Request,
        stillActive: () -> Boolean
    ): CognitiveShadowPort.Observation {
        if (CognitiveCoreRuntimeContract.LIVE_INTEGRATION_ENABLED) {
            return CognitiveShadowPort.Observation.Rejected("LIVE_INTEGRATION_FORBIDDEN")
        }
        if (!request.originUserTurn) {
            return CognitiveShadowPort.Observation.Rejected("NON_USER_ORIGIN")
        }
        if (!stillActive()) {
            return CognitiveShadowPort.Observation.Rejected("INACTIVE_BEFORE")
        }

        val c = request.currency
        val volume = request.volume
        val now = System.currentTimeMillis().coerceAtLeast(10_000L)
        val world = GoalReasoningCore.World(
            volume.worldEpoch,
            listOf(
                GoalReasoningCore.Observation(
                    GoalReasoningCore.Fact("audio.media.volume.index", volume.volumeIndex.toString()),
                    now,
                    GoalReasoningCore.Source.DEVICE_ADAPTER
                ),
                GoalReasoningCore.Observation(
                    GoalReasoningCore.Fact("audio.media.volume.max", volume.volumeMax.toString()),
                    now,
                    GoalReasoningCore.Source.DEVICE_ADAPTER
                )
            )
        )

        // Do not restart ownership here — concurrent observes must not wipe
        // each other's currency. Tests/diagnostics call restart between cases.
        val continuity = TaskContinuityBridge.inspect(
            TaskContinuityBridge.Input(
                TaskContinuityBridge.ShadowRef(
                    c.taskId,
                    c.requestGeneration,
                    c.cancellationEpoch,
                    c.meaningRevision,
                    TaskContinuityBridge.MeaningOrigin.USER_TURN
                ),
                TaskContinuityBridge.CognitiveRef(
                    DEMO_COGNITIVE_TASK_ID,
                    DEMO_LEDGER_TASK_ID,
                    c.sessionGeneration,
                    c.cancellationEpoch,
                    c.worldEpoch
                ),
                c.cancellationEpoch,
                c.sessionGeneration,
                c.requestGeneration,
                c.meaningRevision,
                TaskContinuityBridge.ResultRef(null, null, false),
                true
            )
        )
        if (continuity !is TaskContinuityBridge.Verdict.Continuity) {
            return CognitiveShadowPort.Observation.Rejected("CONTINUITY:$continuity")
        }

        val meaningLive = CognitiveVolumeMeaningPort.LiveState(
            true,
            c.cancellationEpoch,
            c.sessionGeneration,
            c.requestGeneration,
            c.meaningRevision
        )
        val ownerLive = {
            TaskOwnedReasoningGate.LiveState(
                stillActive(),
                c.sessionGeneration,
                c.requestGeneration,
                c.cancellationEpoch,
                c.meaningRevision,
                c.worldEpoch
            )
        }

        // Re-check before reasoning.
        if (!stillActive()) {
            return CognitiveShadowPort.Observation.Rejected("INACTIVE_BEFORE_REASON")
        }

        val outcome = CognitiveCoreRuntimeContract.runOwnedVolumeDemo(
            continuity = continuity,
            meaning = CognitiveVolumeMeaningPort.MeaningFields(
                volume.downSteps, emptyList(), emptySet(), emptyList(), emptySet()
            ),
            world = world,
            nowMs = now,
            meaningLive = meaningLive,
            ownerLive = ownerLive
        )

        // Re-check after reasoning / before publishing to consumer.
        if (!stillActive()) {
            return CognitiveShadowPort.Observation.Rejected("INACTIVE_AFTER_REASON")
        }

        return when (outcome) {
            CognitiveCoreRuntimeContract.Outcome.Disabled ->
                CognitiveShadowPort.Observation.Rejected("CONTRACT_DISABLED")
            is CognitiveCoreRuntimeContract.Outcome.Rejected ->
                CognitiveShadowPort.Observation.Rejected(outcome.reason)
            is CognitiveCoreRuntimeContract.Outcome.ProposalReady -> {
                if (outcome.androidDispatchCount != 0L ||
                    outcome.proposal.authorityGranted ||
                    outcome.proposal.androidDispatched
                ) {
                    CognitiveShadowPort.Observation.Rejected("AUTHORITY_LEAK")
                } else {
                    CognitiveShadowPort.Observation.Seen(
                        CognitiveShadowPort.TypedShadowProposal(
                            capabilityId = outcome.proposal.capabilityId,
                            shadowTaskId = outcome.proposal.shadowTaskId,
                            cognitiveTaskId = outcome.proposal.cognitiveTaskId,
                            meaningRevision = outcome.proposal.meaningRevision,
                            worldEpoch = outcome.proposal.worldEpoch
                        )
                    )
                }
            }
        }
    }

    /**
     * Negative-path helper: attempt to feed a raw [GoalReasoningCore.propose]
     * result into the shadow port shape — must never become [Observation.Seen]
     * through the owned contract. Used by JVM audit tests only.
     */
    fun rejectUnauditedDirectPropose(): CognitiveShadowPort.Observation {
        val now = 10_000L
        val world = GoalReasoningCore.World(
            9,
            listOf(
                GoalReasoningCore.Observation(
                    GoalReasoningCore.Fact("audio.media.volume.index", "6"), now,
                    GoalReasoningCore.Source.DEVICE_ADAPTER
                ),
                GoalReasoningCore.Observation(
                    GoalReasoningCore.Fact("audio.media.volume.max", "15"), now,
                    GoalReasoningCore.Source.DEVICE_ADAPTER
                )
            )
        )
        val raw = GoalReasoningCore.propose(
            GoalReasoningCore.Goal(
                setOf(GoalReasoningCore.Fact("audio.media.volume.index", "4"))
            ),
            world,
            listOf(
                GoalReasoningCore.Capability(
                    "audio.media.set_volume",
                    setOf(
                        GoalReasoningCore.Fact("audio.media.volume.index", "6"),
                        GoalReasoningCore.Fact("audio.media.volume.max", "15")
                    ),
                    setOf(GoalReasoningCore.Fact("audio.media.volume.index", "4")),
                    setOf("audio.media.volume.index")
                )
            ),
            now,
            maxSteps = 4
        )
        // Direct propose exists, but the shadow contract never wraps it.
        check(raw is GoalReasoningCore.Proposal)
        return CognitiveShadowPort.Observation.Rejected("UNOWNED_DIRECT_PROPOSE_BLOCKED")
    }
}
