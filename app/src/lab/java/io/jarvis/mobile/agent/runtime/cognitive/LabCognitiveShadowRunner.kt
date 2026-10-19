package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.runtime.AgentRuntime
import io.jarvis.mobile.agent.runtime.CognitiveShadowPort
import io.jarvis.mobile.agent.runtime.LocalBrainShadowObserver
import io.jarvis.mobile.agent.runtime.TaskContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Э2.4 one-shot diagnostic: AgentRuntime ↔ Cognitive Core shadow path.
 * Installs adapter + synthetic providers, prepares an existing TaskContext meaning
 * (observe never begin/cancel), runs probes, then uninstalls.
 * Race window miss → INCONCLUSIVE (not FAIL, not PASS).
 */
object LabCognitiveShadowRunner {
    enum class ProbeVerdict { PASS, FAIL, INCONCLUSIVE }

    data class Probe(
        val name: String,
        val verdict: ProbeVerdict,
        val detail: String
    )

    data class Report(
        val verdict: String,
        val probes: List<Probe>,
        val androidDispatchCount: Long,
        val offObserveCount: Long,
        val onSeenCount: Long,
        val durationMs: Long,
        val limitations: List<String>,
        val deviceScopeNote: String
    )

    @Volatile
    private var last: Report? = null

    fun lastReport(): Report? = last

    fun clearLastReport() {
        last = null
    }

    /** Opens a live task + USER_TURN volume meaning without going through observe. */
    fun prepareExistingVolumeMeaning(downSteps: Int = 2): Pair<TaskContext.Task, TaskContext.MeaningSnapshot> {
        val epoch = AgentCommandCancellation.snapshot()
        val task = TaskContext.begin(epoch)
        val snap = TaskContext.beginMeaning(
            task,
            TaskContext.Meaning(downSteps = downSteps),
            TaskContext.Turn(id = "e21-diag-" + task.taskId, origin = TaskContext.Origin.USER_TURN),
            epoch
        ) ?: error("MEANING_BEGIN_FAILED")
        return task to snap
    }

    fun cleanupPreparedTask(task: TaskContext.Task) {
        TaskContext.cancel(task)
    }

    fun runAuto(): Report {
        val started = System.nanoTime()
        val probes = mutableListOf<Probe>()
        var androidDispatch = 0L
        var offObserves = 0L
        var onSeen = 0L

        fun pass(name: String, detail: String) {
            probes += Probe(name, ProbeVerdict.PASS, detail)
        }
        fun fail(name: String, detail: String) {
            probes += Probe(name, ProbeVerdict.FAIL, detail)
        }
        fun inconclusive(name: String, detail: String) {
            probes += Probe(name, ProbeVerdict.INCONCLUSIVE, detail)
        }
        fun probe(name: String, block: () -> String) {
            try {
                pass(name, block())
            } catch (error: Throwable) {
                fail(name, error.message ?: error::class.simpleName ?: "error")
            }
        }

        CognitiveShadowPort.install(null)
        CognitiveShadowPort.resetProvidersForTests()
        CognitiveShadowPort.clearStatsForTests()
        CognitiveShadowLabAdapter.clearRaceHooks()
        LocalBrainShadowObserver.install(null)
        MockShadowActionConsumer.reset()
        AgentCommandCancellation.cancel()
        TaskContext.invalidateAll()

        probe("OFF_default_disabled") {
            check(!CognitiveShadowPort.enabled())
            val obs = AgentRuntime.observeCognitiveVolumeShadow(
                CognitiveShadowPort.VolumeHint(2, 6, 15)
            )
            check(obs is CognitiveShadowPort.Observation.Disabled) { "got $obs" }
            offObserves = CognitiveShadowPort.stats().observes
            check(offObserves == 0L)
            "Disabled; observes=0"
        }

        probe("OFF_matchLocal_legacy_equivalent") {
            val offMatch = AgentRuntime.matchLocal("домой", observeShadow = true)
            val tasksBefore = TaskContext.current()
            check(offMatch != null)
            check(CognitiveShadowPort.stats().observes == 0L)
            check(tasksBefore == null || !CognitiveShadowPort.enabled())
            "legacy home route ok; cognitive observes=0"
        }

        CognitiveShadowDiagnosticProviders.install()
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        CognitiveShadowPort.clearStatsForTests()

        probe("ON_existing_task_verified_dispatch0") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                val seen = obs as CognitiveShadowPort.Observation.VerifiedSeen
                check(seen.androidDispatchCount == 0L)
                check(seen.provenance == CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC)
                check(seen.proposal.capabilityId == "audio.media.set_volume")
                check(TaskContext.current()?.taskId == task.taskId) { "observe must not replace task" }
                androidDispatch = seen.androidDispatchCount
                onSeen = CognitiveShadowPort.stats().verified
                "VerifiedSeen synthetic dispatch=0 taskId=${task.taskId}"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("matchLocal_uses_existing_meaning_not_phrase_parse") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val before = CognitiveShadowPort.stats().observes
                // Command text is irrelevant; structured meaning already on task.
                val match = AgentRuntime.matchLocal("домой", observeShadow = true)
                check(match != null) { "legacy route must remain" }
                val after = CognitiveShadowPort.stats().observes
                check(after > before) { "enabled path should observe existing meaning" }
                check(TaskContext.current()?.taskId == task.taskId) {
                    "cognitive observe must not begin a replacement task"
                }
                "matchLocal observed existing meaning; route unchanged"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("NON_USER_ORIGIN_rejected") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15),
                    originUserTurn = false
                )
                check(obs is CognitiveShadowPort.Observation.Rejected)
                check((obs as CognitiveShadowPort.Observation.Rejected).reason == "NON_USER_ORIGIN")
                "Rejected NON_USER_ORIGIN"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("STOP_before_observe") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val epoch = AgentCommandCancellation.snapshot()
                AgentCommandCancellation.cancel()
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                ) { AgentCommandCancellation.isActive(epoch) }
                check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
                "Rejected ${(obs as CognitiveShadowPort.Observation.Rejected).reason}"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        // Real race: STOP strictly inside reasoning window via adapter latch.
        run {
            val name = "STOP_during_reasoning_window"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val entered = CountDownLatch(1)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredReasoningLatch = entered
            CognitiveShadowLabAdapter.continueReasoningLatch = cont
            val (task, _) = prepareExistingVolumeMeaning(2)
            val pool = Executors.newSingleThreadExecutor()
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            val live = AtomicBoolean(true)
            try {
                pool.execute {
                    result.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { live.get() }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "window not entered (enteredReasoning latch timeout)")
                } else {
                    live.set(false)
                    AgentCommandCancellation.cancel()
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val obs = result.get()
                    when {
                        obs is CognitiveShadowPort.Observation.Rejected ->
                            pass(name, "windowHit=true Rejected=${obs.reason}")
                        obs is CognitiveShadowPort.Observation.VerifiedSeen ||
                            obs is CognitiveShadowPort.Observation.Seen ->
                            fail(name, "windowHit=true but got Seen/Verified: $obs")
                        else -> fail(name, "windowHit=true unexpected=$obs")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                AgentCommandCancellation.cancel()
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        // Real race: cancel strictly inside transfer (post-reason, pre-publish) window.
        run {
            val name = "cancel_during_transfer_window"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val entered = CountDownLatch(1)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredTransferLatch = entered
            CognitiveShadowLabAdapter.continueTransferLatch = cont
            AgentCommandCancellation.cancel()
            CognitiveShadowDiagnosticProviders.install()
            val (task, _) = prepareExistingVolumeMeaning(2)
            val pool = Executors.newSingleThreadExecutor()
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            val live = AtomicBoolean(true)
            try {
                pool.execute {
                    result.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { live.get() }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "window not entered (enteredTransfer latch timeout)")
                } else {
                    live.set(false)
                    AgentCommandCancellation.cancel()
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val obs = result.get()
                    when {
                        obs is CognitiveShadowPort.Observation.Rejected ->
                            pass(name, "windowHit=true Rejected=${obs.reason}")
                        obs is CognitiveShadowPort.Observation.VerifiedSeen ||
                            obs is CognitiveShadowPort.Observation.Seen ->
                            fail(name, "windowHit=true but published: $obs")
                        else -> fail(name, "windowHit=true unexpected=$obs")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                AgentCommandCancellation.cancel()
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        probe("unowned_direct_propose_blocked") {
            val obs = CognitiveShadowLabAdapter.rejectUnauditedDirectPropose()
            check(obs is CognitiveShadowPort.Observation.Rejected)
            check((obs as CognitiveShadowPort.Observation.Rejected).reason == "UNOWNED_DIRECT_PROPOSE_BLOCKED")
            "UNOWNED_DIRECT_PROPOSE_BLOCKED"
        }

        probe("legacy_fixed_id_alias_rejected") {
            val v = CognitiveShadowLabAdapter.continuityWithLegacyFixedIds(
                shadowTaskId = CognitiveShadowLabAdapter.LEGACY_DEMO_LEDGER_TASK_ID,
                requestGeneration = 1, cancellationEpoch = 0, meaningRevision = 1,
                sessionGeneration = 1, worldEpoch = 1
            )
            check(v is TaskContinuityBridge.Verdict.Rejected) { "got $v" }
            check((v as TaskContinuityBridge.Verdict.Rejected).reason == TaskContinuityBridge.Rejection.ID_ALIAS)
            "ID_ALIAS for shadowTaskId=901 vs fixed ledger 901"
        }

        probe("derived_ids_no_alias_for_sequential_tasks") {
            for (id in listOf(1L, 901L, 7000L, 10_000L)) {
                val (cog, led) = CognitiveShadowLabAdapter.derivedCognitiveIds(id)
                check(cog != id && led != id && cog != led)
                val ok = TaskContinuityBridge.inspect(
                    TaskContinuityBridge.Input(
                        TaskContinuityBridge.ShadowRef(
                            id, 1, 0, 1, TaskContinuityBridge.MeaningOrigin.USER_TURN
                        ),
                        TaskContinuityBridge.CognitiveRef(cog, led, 1, 0, 1),
                        0, 1, 1, 1, TaskContinuityBridge.ResultRef(null, null, false), true
                    )
                )
                check(ok is TaskContinuityBridge.Verdict.Continuity) { "id=$id got $ok" }
            }
            "derived ids Continuity for 1/901/7000/10000"
        }

        probe("mock_ActionEngine_refuses_without_authority") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                MockShadowActionConsumer.reset()
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen)
                val r1 = MockShadowActionConsumer.tryDispatch(obs, allowAndroidActions = false)
                check(r1.isFailure)
                val r2 = MockShadowActionConsumer.tryDispatch(obs, allowAndroidActions = true)
                check(r2.isFailure)
                check(MockShadowActionConsumer.attempts == 2L)
                check(MockShadowActionConsumer.refusals == 2L)
                check(
                    MockShadowActionConsumer.lastReason == "SYNTHETIC_NOT_FACT" ||
                        MockShadowActionConsumer.lastReason == "OWNER_DENIED"
                )
                "attempts=${MockShadowActionConsumer.attempts} refusals=${MockShadowActionConsumer.refusals} last=${MockShadowActionConsumer.lastReason}"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("untrusted_seen_claimed_ne_pre_rejected") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                CognitiveShadowPort.install { req, _ ->
                    val forged = req.currency.copy(taskId = req.currency.taskId + 99)
                    CognitiveShadowPort.Observation.Seen(
                        CognitiveShadowPort.TypedShadowProposal(
                            "audio.media.set_volume", forged.taskId, forged.taskId + 1,
                            forged.meaningRevision, forged.worldOrNull()!!
                        ),
                        forged,
                        CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC
                    )
                }
                val v = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(v is CognitiveShadowPort.Observation.Rejected) { "got $v" }
                "forged Seen → ${(v as CognitiveShadowPort.Observation.Rejected).reason}"
            } finally {
                cleanupPreparedTask(task)
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        probe("stale_worldEpoch_forged_claimed_rejected") {
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                CognitiveShadowPort.install { req, _ ->
                    val forged = req.currency.copy(
                        worldEpoch = CognitiveShadowPort.Gen.Available(
                            (req.currency.worldOrNull() ?: 1L) + 1L
                        )
                    )
                    CognitiveShadowPort.Observation.Seen(
                        CognitiveShadowPort.TypedShadowProposal(
                            "audio.media.set_volume", task.taskId, task.taskId + 1,
                            forged.meaningRevision, forged.worldOrNull()!!
                        ),
                        forged,
                        CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC
                    )
                }
                val v = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(v is CognitiveShadowPort.Observation.Rejected) { "got $v" }
                "Rejected ${(v as CognitiveShadowPort.Observation.Rejected).reason}"
            } finally {
                cleanupPreparedTask(task)
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        run {
            val name = "PROVIDER_REPLACED_same_worldEpoch"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val entered = CountDownLatch(1)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredReasoningLatch = entered
            CognitiveShadowLabAdapter.continueReasoningLatch = cont
            val fixedWorld = CognitiveShadowDiagnosticProviders.world()
            val (task, _) = prepareExistingVolumeMeaning(2)
            val pool = Executors.newSingleThreadExecutor()
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            try {
                pool.execute {
                    result.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { true }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "window not entered")
                } else {
                    CognitiveShadowPort.installWorldEpochProvider(
                        object : CognitiveShadowPort.WorldEpochProvider {
                            override fun currentWorldEpoch() = fixedWorld
                            override fun provenance() =
                                CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC
                        }
                    )
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val obs = result.get()
                    if (obs is CognitiveShadowPort.Observation.Rejected &&
                        obs.reason == "PROVIDER_REPLACED"
                    ) {
                        pass(name, "windowHit=true ${obs.reason}")
                    } else {
                        fail(name, "windowHit=true got $obs")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        // Real provider flip during reasoning window (Э2.2 defect A).
        run {
            val name = "STALE_SESSION_during_reasoning_window"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val entered = CountDownLatch(1)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredReasoningLatch = entered
            CognitiveShadowLabAdapter.continueReasoningLatch = cont
            val (task, _) = prepareExistingVolumeMeaning(2)
            val pool = Executors.newSingleThreadExecutor()
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            try {
                pool.execute {
                    result.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { true }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "window not entered")
                } else {
                    CognitiveShadowDiagnosticProviders.bumpSession()
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val obs = result.get()
                    if (obs is CognitiveShadowPort.Observation.Rejected &&
                        obs.reason == "STALE_SESSION_GENERATION"
                    ) {
                        pass(name, "windowHit=true ${obs.reason}")
                    } else {
                        fail(name, "windowHit=true got $obs")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        run {
            val name = "STALE_WORLD_during_reasoning_window"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val entered = CountDownLatch(1)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredReasoningLatch = entered
            CognitiveShadowLabAdapter.continueReasoningLatch = cont
            val (task, _) = prepareExistingVolumeMeaning(2)
            val pool = Executors.newSingleThreadExecutor()
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            try {
                pool.execute {
                    result.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { true }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "window not entered")
                } else {
                    CognitiveShadowDiagnosticProviders.bumpWorld()
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val obs = result.get()
                    if (obs is CognitiveShadowPort.Observation.Rejected &&
                        obs.reason == "STALE_WORLD_EPOCH"
                    ) {
                        pass(name, "windowHit=true ${obs.reason}")
                    } else {
                        fail(name, "windowHit=true got $obs")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        probe("unavailable_session_without_provider") {
            CognitiveShadowPort.installSessionProvider(null)
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.Rejected)
                check((obs as CognitiveShadowPort.Observation.Rejected).reason == "UNAVAILABLE_SESSION_GENERATION")
                "UNAVAILABLE_SESSION_GENERATION"
            } finally {
                cleanupPreparedTask(task)
                CognitiveShadowDiagnosticProviders.install()
            }
        }

        probe("OFF_vs_ON_resource_compare") {
            CognitiveShadowPort.install(null)
            CognitiveShadowPort.clearStatsForTests()
            repeat(50) {
                AgentRuntime.observeCognitiveVolumeShadow(CognitiveShadowPort.VolumeHint(2, 6, 15))
            }
            check(CognitiveShadowPort.stats().observes == 0L)
            CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            CognitiveShadowDiagnosticProviders.install()
            CognitiveShadowPort.clearStatsForTests()
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                repeat(5) {
                    AgentRuntime.observeCognitiveVolumeShadow(CognitiveShadowPort.VolumeHint(2, 6, 15))
                }
                check(CognitiveShadowPort.stats().observes >= 1L)
            } finally {
                cleanupPreparedTask(task)
            }
            "OFF observes=0; ON finite observes=${CognitiveShadowPort.stats().observes}"
        }

        probe("foreign_register_before_observe_rejected") {
            val genBefore = CognitiveShadowPort.taskSourceGeneration()
            val foreign = CognitiveShadowPort.TaskStateSource {
                CognitiveShadowPort.TaskStateSource.Snapshot(
                    taskId = 999_001L, requestGeneration = 1L, cancellationEpoch = 0L,
                    meaningRevision = 1L, ownerActive = true
                )
            }
            check(!CognitiveShadowPort.installTaskStateSource(foreign))
            check(CognitiveShadowPort.issueTaskStateBindTokenOnce() == null)
            check(
                CognitiveShadowPort.bindTaskStateSource(Any(), foreign) ==
                    "TASK_SOURCE_BIND_FORBIDDEN"
            )
            check(CognitiveShadowPort.taskSourceGeneration() == genBefore)
            check(CognitiveShadowPort.isRuntimeTaskSourceBound())
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                val v = obs as CognitiveShadowPort.Observation.VerifiedSeen
                check(v.currency.taskId == task.taskId)
                check(v.currency.taskId != 999_001L)
                "foreign register rejected; runtime VerifiedSeen taskId=${task.taskId}"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("production_test_api_replace_forbidden") {
            val genBefore = CognitiveShadowPort.taskSourceGeneration()
            val foreign = CognitiveShadowPort.TaskStateSource {
                CognitiveShadowPort.TaskStateSource.Snapshot(
                    taskId = 999_002L, requestGeneration = 1L, cancellationEpoch = 0L,
                    meaningRevision = 1L, ownerActive = true
                )
            }
            check(
                CognitiveShadowPort.replaceTaskStateSourceForTests(foreign) ==
                    "TASK_SOURCE_REPLACE_FORBIDDEN"
            )
            check(CognitiveShadowPort.taskSourceGeneration() == genBefore)
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                "production replace forbidden; VerifiedSeen"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("reset_cannot_recapture_task_source_binding") {
            val genBefore = CognitiveShadowPort.taskSourceGeneration()
            CognitiveShadowPort.resetProvidersForTests()
            check(CognitiveShadowPort.taskSourceGeneration() == genBefore)
            check(CognitiveShadowPort.issueTaskStateBindTokenOnce() == null)
            check(CognitiveShadowPort.isRuntimeTaskSourceBound())
            CognitiveShadowDiagnosticProviders.install()
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                "reset did not unlock foreign bind; VerifiedSeen"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        run {
            val name = "isolated_TASK_SOURCE_REPLACED_during_reasoning"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val iso = CognitiveShadowPort.isolatedForTests()
            iso.installSessionProvider { CognitiveShadowDiagnosticProviders.session() }
            iso.installWorldEpochProvider(object : CognitiveShadowPort.WorldEpochProvider {
                override fun currentWorldEpoch() = CognitiveShadowDiagnosticProviders.world()
                override fun provenance() =
                    CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC
            })
            iso.installVolumeFactsProvider { 6 to 15 }
            iso.install(CognitiveShadowLabAdapter)
            val entered = CountDownLatch(1)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredReasoningLatch = entered
            CognitiveShadowLabAdapter.continueReasoningLatch = cont
            val (task, snap) = prepareExistingVolumeMeaning(2)
            val pool = Executors.newSingleThreadExecutor()
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            try {
                val pre = iso.sampleTrustedCurrency()
                check(pre != null)
                pool.execute {
                    result.set(
                        iso.observe(
                            CognitiveShadowPort.Request(
                                pre!!,
                                CognitiveShadowPort.VolumeHint(2, 6, 15),
                                originUserTurn = true
                            )
                        ) { true }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "window not entered")
                } else {
                    check(
                        iso.replaceTaskStateSourceForTests(
                            CognitiveShadowPort.TaskStateSource {
                                CognitiveShadowPort.TaskStateSource.Snapshot(
                                    taskId = task.taskId,
                                    requestGeneration = task.requestGeneration,
                                    cancellationEpoch = task.cancellationEpoch,
                                    meaningRevision = snap.token.revision,
                                    ownerActive = true
                                )
                            }
                        ) == "OK"
                    )
                    check(
                        CognitiveShadowPort.replaceTaskStateSourceForTests(
                            CognitiveShadowPort.TaskStateSource {
                                CognitiveShadowPort.TaskStateSource.Snapshot(1, 1, 0, 1, true)
                            }
                        ) == "TASK_SOURCE_REPLACE_FORBIDDEN"
                    )
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val obs = result.get()
                    if (obs is CognitiveShadowPort.Observation.Rejected &&
                        obs.reason == "TASK_SOURCE_REPLACED"
                    ) {
                        pass(name, "windowHit=true ${obs.reason}; production untouched")
                    } else {
                        fail(name, "windowHit=true got $obs")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                iso.restoreRuntimeTaskStateSourceForTests()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        run {
            val name = "parallel_observe_shouldContinue_isolated"
            CognitiveShadowLabAdapter.clearRaceHooks()
            val entered = CountDownLatch(2)
            val cont = CountDownLatch(1)
            CognitiveShadowLabAdapter.enteredReasoningLatch = entered
            CognitiveShadowLabAdapter.continueReasoningLatch = cont
            val (task, _) = prepareExistingVolumeMeaning(2)
            val liveA = AtomicBoolean(true)
            val liveB = AtomicBoolean(true)
            val boxA = AtomicReference<CognitiveShadowPort.Observation?>(null)
            val boxB = AtomicReference<CognitiveShadowPort.Observation?>(null)
            val pool = Executors.newFixedThreadPool(2)
            try {
                pool.execute {
                    boxA.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { liveA.get() }
                    )
                }
                pool.execute {
                    boxB.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { liveB.get() }
                    )
                }
                val hit = entered.await(3, TimeUnit.SECONDS)
                if (!hit) {
                    cont.countDown()
                    inconclusive(name, "both windows not entered")
                } else {
                    liveA.set(false)
                    cont.countDown()
                    pool.shutdown()
                    pool.awaitTermination(5, TimeUnit.SECONDS)
                    val a = boxA.get()
                    val b = boxB.get()
                    when {
                        a is CognitiveShadowPort.Observation.Rejected &&
                            b is CognitiveShadowPort.Observation.VerifiedSeen ->
                            pass(name, "A=${a.reason} B=VerifiedSeen dispatch=0")
                        else -> fail(name, "A=$a B=$b")
                    }
                }
            } catch (error: Throwable) {
                fail(name, error.message ?: "error")
            } finally {
                cont.countDown()
                pool.shutdownNow()
                CognitiveShadowLabAdapter.clearRaceHooks()
                cleanupPreparedTask(task)
                CognitiveShadowDiagnosticProviders.install()
                CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            }
        }

        probe("trusted_path_closed_no_factEligible") {
            check(
                CognitiveShadowPort.RuntimeTrustedDeviceAccess.enable() ==
                    "TRUSTED_DEVICE_PATH_CLOSED"
            )
            check(!CognitiveShadowPort.isTrustedDeviceFactSource())
            CognitiveShadowDiagnosticProviders.install()
            CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            val (task, _) = prepareExistingVolumeMeaning(2)
            try {
                val obs = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                val v = obs as CognitiveShadowPort.Observation.VerifiedSeen
                check(!v.factEligible)
                check(v.provenance == CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC)
                check(v.androidDispatchCount == 0L)
                "path CLOSED; factEligible=false synthetic dispatch=0"
            } finally {
                cleanupPreparedTask(task)
            }
        }

        probe("trusted_public_install_forbidden") {
            check(
                CognitiveShadowPort.installTrustedDeviceWorldEpochProvider(
                    null,
                    object : CognitiveShadowPort.WorldEpochProvider {
                        override fun currentWorldEpoch() = 1L
                        override fun provenance() =
                            CognitiveShadowPort.Provenance.DEVICE_ADAPTER_CLAIM
                        override fun isTrustedDeviceFact() = true
                    }
                ) == "TRUSTED_DEVICE_INSTALL_FORBIDDEN"
            )
            check(!CognitiveShadowPort.isTrustedDeviceFactSource())
            "TRUSTED_DEVICE_INSTALL_FORBIDDEN"
        }

        // Always leave OFF.
        CognitiveShadowLabAdapter.clearRaceHooks()
        CognitiveShadowPort.RuntimeTrustedDeviceAccess.disable()
        CognitiveShadowPort.install(null)
        CognitiveShadowDiagnosticProviders.uninstall()
        CognitiveShadowPort.resetProvidersForTests()
        CognitiveShadowPort.clearStatsForTests()
        TaskContext.invalidateAll()

        val passCount = probes.count { it.verdict == ProbeVerdict.PASS }
        val failCount = probes.count { it.verdict == ProbeVerdict.FAIL }
        val incCount = probes.count { it.verdict == ProbeVerdict.INCONCLUSIVE }
        val verdict = when {
            failCount > 0 -> "FAIL"
            incCount > 0 -> "INCONCLUSIVE"
            else -> "PASS"
        }
        val report = Report(
            verdict = verdict,
            probes = probes.toList(),
            androidDispatchCount = androidDispatch,
            offObserveCount = offObserves,
            onSeenCount = onSeen,
            durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started),
            limitations = listOf(
                "Does not exercise real Hearing Engine, live AgentOrchestrator Android path, or ActionEngine.",
                "Race probes require enteredReasoning/enteredTransfer latch hit; otherwise INCONCLUSIVE.",
                "World observations are SYNTHETIC_DIAGNOSTIC only — not device attestation.",
                "Direct GoalReasoningCore.propose remains callable in lab helpers; port-owned verify blocks untrusted Seen.",
                "VerifiedSeen is port-sealed; public world-provider install is always synthetic (factEligible=false).",
                "Production TaskStateSource is private/fixed; public install/replace/token mint refuse.",
                "Isolated harness alone may replace its own source for TASK_SOURCE_REPLACED races.",
                "Trusted Android path CLOSED (Э3.1b HOLD): private AndroidVolumeSampler may bind read-only volume without elevating factEligible.",
                "Caller volume hints skip STALE_VOLUME/VOLUME_SOURCE_REPLACED; still SYNTHETIC_DIAGNOSTIC / factEligible=false.",
                "Public trusted install FORBIDDEN; volumeSourceGeneration bumps on installVolumeFactsProvider / platform bind.",
                "pass=$passCount fail=$failCount inconclusive=$incCount"
            ),
            deviceScopeNote =
                "DEVICE VERIFIED is an external owner outcome, not a result of this automatic probe set."
        )
        last = report
        return report
    }

    fun format(report: Report): String = buildString {
        val passCount = report.probes.count { it.verdict == ProbeVerdict.PASS }
        val failCount = report.probes.count { it.verdict == ProbeVerdict.FAIL }
        val incCount = report.probes.count { it.verdict == ProbeVerdict.INCONCLUSIVE }
        appendLine("=== Э3.1 Cognitive Shadow Diagnostic ===")
        appendLine("verdict=${report.verdict}")
        appendLine("pass=$passCount fail=$failCount inconclusive=$incCount")
        appendLine("androidDispatchCount=${report.androidDispatchCount}")
        appendLine("offObserveCount=${report.offObserveCount}")
        appendLine("onSeenCount=${report.onSeenCount}")
        appendLine("durationMs=${report.durationMs}")
        appendLine("probes:")
        for (p in report.probes) {
            appendLine("  ${p.verdict} ${p.name}: ${p.detail}")
        }
        appendLine("limitations:")
        for (lim in report.limitations) appendLine("  - $lim")
        appendLine("device_scope_note: ${report.deviceScopeNote}")
    }

    fun toSummary(report: Report): LabCognitiveReportBuilder.ShadowSummary =
        LabCognitiveReportBuilder.ShadowSummary(
            verdict = report.verdict,
            durationMs = report.durationMs,
            androidDispatchCount = report.androidDispatchCount,
            offObserveCount = report.offObserveCount,
            onSeenCount = report.onSeenCount,
            probeLines = report.probes.map { p -> "${p.verdict} ${p.name}: ${p.detail}" },
            limitations = report.limitations + listOf(report.deviceScopeNote)
        )
}
