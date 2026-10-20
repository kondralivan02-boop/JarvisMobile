package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.runtime.AgentRuntime
import io.jarvis.mobile.agent.runtime.CognitiveShadowPort
import io.jarvis.mobile.agent.runtime.TaskContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Lab Cognitive Shadow diagnostic (A2).
 *
 * [runAuto] runs exclusively against [CognitiveShadowPort.isolatedForTests] and must
 * never mutate production cancellation epoch, production TaskContext, or production
 * CognitiveShadowPort adapters/providers. OBSERVE-ONLY; OFF by default on production;
 * factEligible stays false (trusted path HOLD).
 *
 * [prepareExistingVolumeMeaning] remains for JVM unit harnesses that intentionally
 * own the process TaskContext — it is **not** used by [runAuto].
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

    /**
     * JVM-harness helper only. Mutates process [TaskContext] — do **not** call from
     * [runAuto] (A2 isolation).
     */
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

    private class ProductionSnapshot(
        val epoch: Long,
        val taskId: Long?,
        val taskRequestGeneration: Long?,
        val enabled: Boolean,
        val sessionProviderGeneration: Long,
        val worldProviderGeneration: Long,
        val volumeSourceGeneration: Long,
        val taskSourceGeneration: Long
    )

    private fun captureProduction(): ProductionSnapshot {
        val task = TaskContext.current()
        return ProductionSnapshot(
            epoch = AgentCommandCancellation.snapshot(),
            taskId = task?.taskId,
            taskRequestGeneration = task?.requestGeneration,
            enabled = CognitiveShadowPort.enabled(),
            sessionProviderGeneration = CognitiveShadowPort.sessionProviderGeneration(),
            worldProviderGeneration = CognitiveShadowPort.worldProviderGeneration(),
            volumeSourceGeneration = CognitiveShadowPort.volumeSourceGeneration(),
            taskSourceGeneration = CognitiveShadowPort.taskSourceGeneration()
        )
    }

    /**
     * Production adapters/providers/enabled must be bit-identical.
     * Global epoch may only **increase** if an external user STOP ran during the
     * diagnostic; [runAuto] itself must never call cancel. When epoch is unchanged,
     * the pre-existing TaskContext identity must still be live.
     */
    private fun assertProductionUnchanged(before: ProductionSnapshot, detail: String) {
        val after = captureProduction()
        check(after.epoch >= before.epoch) {
            "$detail: epoch went backwards ${before.epoch}→${after.epoch}"
        }
        check(after.enabled == before.enabled) {
            "$detail: enabled ${before.enabled}→${after.enabled}"
        }
        check(after.sessionProviderGeneration == before.sessionProviderGeneration) {
            "$detail: sessionGen ${before.sessionProviderGeneration}→${after.sessionProviderGeneration}"
        }
        check(after.worldProviderGeneration == before.worldProviderGeneration) {
            "$detail: worldGen ${before.worldProviderGeneration}→${after.worldProviderGeneration}"
        }
        check(after.volumeSourceGeneration == before.volumeSourceGeneration) {
            "$detail: volumeGen ${before.volumeSourceGeneration}→${after.volumeSourceGeneration}"
        }
        check(after.taskSourceGeneration == before.taskSourceGeneration) {
            "$detail: taskSourceGen ${before.taskSourceGeneration}→${after.taskSourceGeneration}"
        }
        if (after.epoch == before.epoch) {
            check(after.taskId == before.taskId) {
                "$detail: taskId ${before.taskId}→${after.taskId} without external STOP"
            }
            check(after.taskRequestGeneration == before.taskRequestGeneration) {
                "$detail: requestGeneration ${before.taskRequestGeneration}→${after.taskRequestGeneration}"
            }
            val live = TaskContext.current()
            if (before.taskId != null && live != null) {
                check(TaskContext.isFresh(live)) { "$detail: live task not fresh" }
            }
        }
    }

    /**
     * Isolated-only diagnostic harness. All providers/adapters/task-source live on
     * [iso]; diagnostic STOP is [ownerActive]/[stillActive], never global cancel.
     */
    private class IsolatedDiag {
        val iso: CognitiveShadowPort.Isolated = CognitiveShadowPort.isolatedForTests()
        val session = AtomicLong(1L)
        val world = AtomicLong(1L)
        val ownerActive = AtomicBoolean(true)
        val taskId = AtomicLong(700_001L)
        val requestGeneration = AtomicLong(1L)
        val meaningRevision = AtomicLong(1L)
        /** Local diagnostic cancellation token — not [AgentCommandCancellation]. */
        val diagnosticEpoch = AtomicLong(0L)
        val volume = CognitiveShadowPort.VolumeHint(2, 6, 15)

        fun installDiagnosticProviders() {
            iso.installSessionProvider { session.get() }
            iso.installWorldEpochProvider(object : CognitiveShadowPort.WorldEpochProvider {
                override fun currentWorldEpoch(): Long = world.get()
                override fun provenance() = CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC
            })
            iso.installVolumeFactsProvider { 6 to 15 }
        }

        fun bindDiagnosticTaskSource() {
            check(
                iso.replaceTaskStateSourceForTests(
                    CognitiveShadowPort.TaskStateSource {
                        CognitiveShadowPort.TaskStateSource.Snapshot(
                            taskId = taskId.get(),
                            requestGeneration = requestGeneration.get(),
                            cancellationEpoch = diagnosticEpoch.get(),
                            meaningRevision = meaningRevision.get(),
                            ownerActive = ownerActive.get()
                        )
                    }
                ) == "OK"
            )
        }

        fun observe(
            stillActive: () -> Boolean = { true },
            originUserTurn: Boolean = true,
            volumeHint: CognitiveShadowPort.VolumeHint = volume,
            callerSuppliedVolumeHint: Boolean = true
        ): CognitiveShadowPort.Observation {
            // Mirror production: no adapter → Disabled without sampling task state.
            if (!iso.enabled()) return CognitiveShadowPort.Observation.Disabled
            val pre = iso.sampleTrustedCurrency()
                ?: return CognitiveShadowPort.Observation.Rejected("UNAVAILABLE_TASK_STATE")
            return iso.observe(
                CognitiveShadowPort.Request(
                    currency = pre,
                    volume = volumeHint,
                    originUserTurn = originUserTurn,
                    callerSuppliedVolumeHint = callerSuppliedVolumeHint
                )
            ) { stillActive() && ownerActive.get() }
        }

        /** Diagnostic STOP — does not bump global [AgentCommandCancellation]. */
        fun diagnosticStop() {
            ownerActive.set(false)
            diagnosticEpoch.incrementAndGet()
        }

        fun teardown() {
            CognitiveShadowLabAdapter.clearRaceHooks()
            iso.install(null)
            iso.resetProvidersForTests()
            iso.restoreRuntimeTaskStateSourceForTests()
            iso.clearStatsForTests()
            ownerActive.set(true)
            diagnosticEpoch.set(0L)
        }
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

        // Snapshot production BEFORE any diagnostic work. Must match at the end.
        val productionBefore = captureProduction()
        val diag = IsolatedDiag()
        MockShadowActionConsumer.reset()
        CognitiveShadowLabAdapter.clearRaceHooks()

        try {
            probe("OFF_default_disabled_isolated") {
                check(!diag.iso.enabled())
                check(CognitiveShadowPort.enabled() == productionBefore.enabled)
                val obs = diag.observe()
                check(obs is CognitiveShadowPort.Observation.Disabled) { "got $obs" }
                offObserves = diag.iso.stats().observes
                check(offObserves == 0L)
                "Isolated Disabled; production enabled=${productionBefore.enabled} unchanged"
            }

            probe("OFF_matchLocal_legacy_read_only") {
                // Read-only production route check — does not install production adapter.
                val offMatch = AgentRuntime.matchLocal("домой", observeShadow = true)
                check(offMatch != null)
                check(CognitiveShadowPort.enabled() == productionBefore.enabled)
                check(AgentCommandCancellation.snapshot() == productionBefore.epoch)
                "legacy home route ok; production untouched"
            }

            diag.installDiagnosticProviders()
            diag.bindDiagnosticTaskSource()
            diag.iso.install(CognitiveShadowLabAdapter)
            diag.iso.clearStatsForTests()

            probe("ON_isolated_VerifiedSeen_dispatch0") {
                val obs = diag.observe()
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                val seen = obs as CognitiveShadowPort.Observation.VerifiedSeen
                check(seen.androidDispatchCount == 0L)
                check(seen.provenance == CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC)
                check(!seen.factEligible && seen.diagnosticOnly)
                check(seen.proposal.capabilityId == "audio.media.set_volume")
                check(seen.currency.taskId == diag.taskId.get())
                androidDispatch = seen.androidDispatchCount
                onSeen = diag.iso.stats().verified
                "VerifiedSeen synthetic dispatch=0 taskId=${seen.currency.taskId}"
            }

            probe("NON_USER_ORIGIN_rejected") {
                val obs = diag.observe(originUserTurn = false)
                check(obs is CognitiveShadowPort.Observation.Rejected)
                check((obs as CognitiveShadowPort.Observation.Rejected).reason == "NON_USER_ORIGIN")
                "Rejected NON_USER_ORIGIN"
            }

            probe("diagnostic_STOP_before_observe") {
                diag.diagnosticStop()
                val obs = diag.observe()
                // ownerActive=false → UNAVAILABLE or UNTRUSTED_OWNER_INACTIVE / Rejected
                check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
                diag.ownerActive.set(true)
                diag.diagnosticEpoch.set(0L)
                diag.bindDiagnosticTaskSource()
                "Rejected ${(obs as CognitiveShadowPort.Observation.Rejected).reason}; global epoch untouched"
            }

            run {
                val name = "diagnostic_STOP_during_reasoning_window"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(1)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredReasoningLatch = entered
                CognitiveShadowLabAdapter.continueReasoningLatch = cont
                val live = AtomicBoolean(true)
                val pool = Executors.newSingleThreadExecutor()
                val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
                try {
                    pool.execute {
                        result.set(diag.observe(stillActive = { live.get() }))
                    }
                    val hit = entered.await(3, TimeUnit.SECONDS)
                    if (!hit) {
                        cont.countDown()
                        inconclusive(name, "window not entered (enteredReasoning latch timeout)")
                    } else {
                        live.set(false)
                        diag.diagnosticStop()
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
                    diag.ownerActive.set(true)
                    diag.diagnosticEpoch.set(0L)
                    diag.bindDiagnosticTaskSource()
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            run {
                val name = "diagnostic_STOP_during_transfer_window"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(1)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredTransferLatch = entered
                CognitiveShadowLabAdapter.continueTransferLatch = cont
                val live = AtomicBoolean(true)
                val pool = Executors.newSingleThreadExecutor()
                val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
                try {
                    pool.execute {
                        result.set(diag.observe(stillActive = { live.get() }))
                    }
                    val hit = entered.await(3, TimeUnit.SECONDS)
                    if (!hit) {
                        cont.countDown()
                        inconclusive(name, "window not entered (enteredTransfer latch timeout)")
                    } else {
                        live.set(false)
                        diag.diagnosticStop()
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
                    diag.ownerActive.set(true)
                    diag.diagnosticEpoch.set(0L)
                    diag.bindDiagnosticTaskSource()
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            probe("unowned_direct_propose_blocked") {
                val obs = CognitiveShadowLabAdapter.rejectUnauditedDirectPropose()
                check(obs is CognitiveShadowPort.Observation.Rejected)
                check(
                    (obs as CognitiveShadowPort.Observation.Rejected).reason ==
                        "UNOWNED_DIRECT_PROPOSE_BLOCKED"
                )
                "UNOWNED_DIRECT_PROPOSE_BLOCKED"
            }

            probe("legacy_fixed_id_alias_rejected") {
                val v = CognitiveShadowLabAdapter.continuityWithLegacyFixedIds(
                    shadowTaskId = CognitiveShadowLabAdapter.LEGACY_DEMO_LEDGER_TASK_ID,
                    requestGeneration = 1, cancellationEpoch = 0, meaningRevision = 1,
                    sessionGeneration = 1, worldEpoch = 1
                )
                check(v is TaskContinuityBridge.Verdict.Rejected) { "got $v" }
                check(
                    (v as TaskContinuityBridge.Verdict.Rejected).reason ==
                        TaskContinuityBridge.Rejection.ID_ALIAS
                )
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
                MockShadowActionConsumer.reset()
                val obs = diag.observe()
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
                "attempts=${MockShadowActionConsumer.attempts} refusals=${MockShadowActionConsumer.refusals}"
            }

            probe("untrusted_seen_claimed_ne_pre_rejected") {
                diag.iso.install { req, _ ->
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
                val v = diag.observe()
                check(v is CognitiveShadowPort.Observation.Rejected) { "got $v" }
                diag.iso.install(CognitiveShadowLabAdapter)
                "forged Seen → ${(v as CognitiveShadowPort.Observation.Rejected).reason}"
            }

            run {
                val name = "PROVIDER_REPLACED_same_worldEpoch"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(1)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredReasoningLatch = entered
                CognitiveShadowLabAdapter.continueReasoningLatch = cont
                val fixedWorld = diag.world.get()
                val pool = Executors.newSingleThreadExecutor()
                val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
                try {
                    pool.execute { result.set(diag.observe()) }
                    val hit = entered.await(3, TimeUnit.SECONDS)
                    if (!hit) {
                        cont.countDown()
                        inconclusive(name, "window not entered")
                    } else {
                        diag.iso.installWorldEpochProvider(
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
                    diag.installDiagnosticProviders()
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            run {
                val name = "STALE_SESSION_during_reasoning_window"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(1)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredReasoningLatch = entered
                CognitiveShadowLabAdapter.continueReasoningLatch = cont
                val pool = Executors.newSingleThreadExecutor()
                val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
                try {
                    pool.execute { result.set(diag.observe()) }
                    val hit = entered.await(3, TimeUnit.SECONDS)
                    if (!hit) {
                        cont.countDown()
                        inconclusive(name, "window not entered")
                    } else {
                        diag.session.incrementAndGet()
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
                    diag.session.set(1L)
                    diag.installDiagnosticProviders()
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            run {
                val name = "STALE_WORLD_during_reasoning_window"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(1)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredReasoningLatch = entered
                CognitiveShadowLabAdapter.continueReasoningLatch = cont
                val pool = Executors.newSingleThreadExecutor()
                val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
                try {
                    pool.execute { result.set(diag.observe()) }
                    val hit = entered.await(3, TimeUnit.SECONDS)
                    if (!hit) {
                        cont.countDown()
                        inconclusive(name, "window not entered")
                    } else {
                        diag.world.incrementAndGet()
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
                    diag.world.set(1L)
                    diag.installDiagnosticProviders()
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            probe("unavailable_session_without_provider") {
                diag.iso.installSessionProvider(null)
                val obs = diag.observe()
                check(obs is CognitiveShadowPort.Observation.Rejected)
                check(
                    (obs as CognitiveShadowPort.Observation.Rejected).reason ==
                        "UNAVAILABLE_SESSION_GENERATION"
                )
                diag.installDiagnosticProviders()
                "UNAVAILABLE_SESSION_GENERATION"
            }

            probe("OFF_vs_ON_resource_compare_isolated") {
                diag.iso.install(null)
                diag.iso.clearStatsForTests()
                repeat(50) { diag.observe() }
                check(diag.iso.stats().observes == 0L)
                diag.iso.install(CognitiveShadowLabAdapter)
                diag.iso.clearStatsForTests()
                repeat(5) { diag.observe() }
                check(diag.iso.stats().observes >= 1L)
                "OFF observes=0; ON finite observes=${diag.iso.stats().observes}"
            }

            probe("foreign_register_production_apis_refuse") {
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
                check(
                    CognitiveShadowPort.replaceTaskStateSourceForTests(foreign) ==
                        "TASK_SOURCE_REPLACE_FORBIDDEN"
                )
                check(CognitiveShadowPort.taskSourceGeneration() == genBefore)
                check(CognitiveShadowPort.isRuntimeTaskSourceBound())
                "production bind/replace refuse; taskSourceGen unchanged"
            }

            run {
                val name = "isolated_TASK_SOURCE_REPLACED_during_reasoning"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(1)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredReasoningLatch = entered
                CognitiveShadowLabAdapter.continueReasoningLatch = cont
                val pool = Executors.newSingleThreadExecutor()
                val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
                try {
                    val pre = diag.iso.sampleTrustedCurrency()
                    check(pre != null)
                    pool.execute {
                        result.set(
                            diag.iso.observe(
                                CognitiveShadowPort.Request(pre!!, diag.volume, originUserTurn = true)
                            ) { true }
                        )
                    }
                    val hit = entered.await(3, TimeUnit.SECONDS)
                    if (!hit) {
                        cont.countDown()
                        inconclusive(name, "window not entered")
                    } else {
                        check(
                            diag.iso.replaceTaskStateSourceForTests(
                                CognitiveShadowPort.TaskStateSource {
                                    CognitiveShadowPort.TaskStateSource.Snapshot(
                                        taskId = diag.taskId.get(),
                                        requestGeneration = diag.requestGeneration.get(),
                                        cancellationEpoch = diag.diagnosticEpoch.get(),
                                        meaningRevision = diag.meaningRevision.get(),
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
                    CognitiveShadowLabAdapter.clearRaceHooks()
                    diag.bindDiagnosticTaskSource()
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            run {
                val name = "parallel_observe_shouldContinue_isolated"
                CognitiveShadowLabAdapter.clearRaceHooks()
                val entered = CountDownLatch(2)
                val cont = CountDownLatch(1)
                CognitiveShadowLabAdapter.enteredReasoningLatch = entered
                CognitiveShadowLabAdapter.continueReasoningLatch = cont
                val liveA = AtomicBoolean(true)
                val liveB = AtomicBoolean(true)
                val boxA = AtomicReference<CognitiveShadowPort.Observation?>(null)
                val boxB = AtomicReference<CognitiveShadowPort.Observation?>(null)
                val pool = Executors.newFixedThreadPool(2)
                try {
                    pool.execute { boxA.set(diag.observe(stillActive = { liveA.get() })) }
                    pool.execute { boxB.set(diag.observe(stillActive = { liveB.get() })) }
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
                    diag.iso.install(CognitiveShadowLabAdapter)
                }
            }

            probe("trusted_path_closed_no_factEligible") {
                check(
                    CognitiveShadowPort.RuntimeTrustedDeviceAccess.enable() ==
                        "TRUSTED_DEVICE_PATH_CLOSED"
                )
                check(!CognitiveShadowPort.isTrustedDeviceFactSource())
                check(diag.iso.activateRuntimeOwnedTrustedWorld() == "TRUSTED_DEVICE_PATH_CLOSED")
                val obs = diag.observe()
                check(obs is CognitiveShadowPort.Observation.VerifiedSeen) { "got $obs" }
                val v = obs as CognitiveShadowPort.Observation.VerifiedSeen
                check(!v.factEligible)
                check(v.provenance == CognitiveShadowPort.Provenance.SYNTHETIC_DIAGNOSTIC)
                check(v.androidDispatchCount == 0L)
                "path CLOSED; factEligible=false synthetic dispatch=0"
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

            probe("production_snapshot_unchanged_after_diag") {
                assertProductionUnchanged(productionBefore, "end-of-runAuto")
                "epoch/task/providers/enabled identical to pre-diag snapshot"
            }
        } finally {
            // Teardown Isolated only — never cancel/invalidate/install production.
            diag.teardown()
            MockShadowActionConsumer.reset()
        }

        // Final hard gate: production must still match the opening snapshot.
        try {
            assertProductionUnchanged(productionBefore, "post-teardown")
        } catch (error: Throwable) {
            fail("production_isolation_gate", error.message ?: "production mutated")
        }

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
                "A2: runAuto uses CognitiveShadowPort.Isolated only — no production cancel/invalidate/provider install.",
                "Diagnostic STOP is Isolated ownerActive/stillActive — not AgentCommandCancellation.cancel().",
                "prepareExistingVolumeMeaning remains JVM-harness-only and is unused by runAuto.",
                "Does not exercise real Hearing Engine, live AgentOrchestrator Android path, or ActionEngine.",
                "Race probes require enteredReasoning/enteredTransfer latch hit; otherwise INCONCLUSIVE.",
                "World observations are SYNTHETIC_DIAGNOSTIC only — not device attestation.",
                "Trusted Android path CLOSED (HOLD): factEligible=false; androidDispatchCount=0.",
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
        appendLine("=== A2 Cognitive Shadow Diagnostic (Isolated) ===")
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
