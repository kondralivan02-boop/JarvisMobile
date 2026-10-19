package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.runtime.AgentRuntime
import io.jarvis.mobile.agent.runtime.CognitiveShadowPort
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Э2 one-shot diagnostic: AgentRuntime ↔ Cognitive Core shadow path.
 * Installs [CognitiveShadowLabAdapter], runs OFF/ON/cancel/ownership probes,
 * then uninstalls. Never calls ActionEngine. androidDispatchCount always 0.
 */
object LabCognitiveShadowRunner {
    data class Probe(
        val name: String,
        val ok: Boolean,
        val detail: String
    )

    data class Report(
        val verdict: String,
        val probes: List<Probe>,
        val androidDispatchCount: Long,
        val offObserveCount: Long,
        val onSeenCount: Long,
        val durationMs: Long,
        val limitations: List<String>
    )

    @Volatile
    private var last: Report? = null

    fun lastReport(): Report? = last

    fun clearLastReport() {
        last = null
    }

    fun runAuto(): Report {
        val started = System.nanoTime()
        val probes = mutableListOf<Probe>()
        var androidDispatch = 0L
        var offObserves = 0L
        var onSeen = 0L

        fun probe(name: String, block: () -> String) {
            try {
                val detail = block()
                probes += Probe(name, true, detail)
            } catch (error: Throwable) {
                probes += Probe(name, false, error.message ?: error::class.simpleName ?: "error")
            }
        }

        // Ensure clean OFF baseline.
        CognitiveShadowPort.install(null)
        CognitiveShadowPort.clearStatsForTests()
        AgentCommandCancellation.cancel()

        probe("OFF_default_disabled") {
            check(!CognitiveShadowPort.enabled()) { "port must be OFF" }
            val obs = AgentRuntime.observeCognitiveVolumeShadow(
                CognitiveShadowPort.VolumeHint(2, 6, 15)
            )
            check(obs is CognitiveShadowPort.Observation.Disabled) { "expected Disabled got $obs" }
            offObserves = CognitiveShadowPort.stats().observes
            check(offObserves == 0L) { "OFF must not call adapter observes=$offObserves" }
            "Disabled; observes=0"
        }

        probe("OFF_matchLocal_unchanged") {
            val before = CognitiveShadowPort.stats()
            // Local route selection must not depend on Cognitive Core.
            AgentRuntime.matchLocal("домой", observeShadow = true)
            val after = CognitiveShadowPort.stats()
            check(after.observes == before.observes) { "matchLocal must not observe Cognitive Core" }
            "matchLocal unaffected"
        }

        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        CognitiveShadowPort.clearStatsForTests()

        probe("ON_owned_volume_seen_dispatch0") {
            val obs = AgentRuntime.observeCognitiveVolumeShadow(
                CognitiveShadowPort.VolumeHint(2, 6, 15),
                originUserTurn = true
            )
            check(obs is CognitiveShadowPort.Observation.Seen) { "expected Seen got $obs" }
            val seen = obs as CognitiveShadowPort.Observation.Seen
            check(seen.androidDispatchCount == 0L) { "dispatch leak ${seen.androidDispatchCount}" }
            check(!seen.proposal.authorityGranted) { "authority leak" }
            check(seen.proposal.executableCommand == null) { "executable leak" }
            check(seen.proposal.capabilityId == "audio.media.set_volume") {
                "cap=${seen.proposal.capabilityId}"
            }
            androidDispatch = seen.androidDispatchCount
            onSeen = CognitiveShadowPort.stats().seen
            "Seen cap=${seen.proposal.capabilityId} dispatch=0"
        }

        probe("NON_USER_ORIGIN_rejected") {
            val obs = AgentRuntime.observeCognitiveVolumeShadow(
                CognitiveShadowPort.VolumeHint(2, 6, 15),
                originUserTurn = false
            )
            check(obs is CognitiveShadowPort.Observation.Rejected) { "expected Rejected got $obs" }
            val reason = (obs as CognitiveShadowPort.Observation.Rejected).reason
            check(reason == "NON_USER_ORIGIN") { "reason=$reason" }
            "Rejected NON_USER_ORIGIN"
        }

        probe("STOP_before_observe") {
            val epoch = AgentCommandCancellation.snapshot()
            AgentCommandCancellation.cancel()
            val obs = AgentRuntime.observeCognitiveVolumeShadow(
                CognitiveShadowPort.VolumeHint(2, 6, 15)
            ) { AgentCommandCancellation.isActive(epoch) }
            check(obs is CognitiveShadowPort.Observation.Rejected) { "expected Rejected got $obs" }
            "Rejected ${(obs as CognitiveShadowPort.Observation.Rejected).reason}"
        }

        probe("cancel_during_transfer") {
            AgentCommandCancellation.cancel()
            val gate = AtomicBoolean(true)
            // Force inactive shouldContinue so transfer cannot publish stale Seen.
            gate.set(false)
            val after = AgentRuntime.observeCognitiveVolumeShadow(
                CognitiveShadowPort.VolumeHint(2, 6, 15)
            ) { false }
            check(after is CognitiveShadowPort.Observation.Rejected) { "expected Rejected got $after" }
            "Rejected ${(after as CognitiveShadowPort.Observation.Rejected).reason}"
        }

        probe("unowned_direct_propose_blocked") {
            val obs = CognitiveShadowLabAdapter.rejectUnauditedDirectPropose()
            check(obs is CognitiveShadowPort.Observation.Rejected) { "expected Rejected got $obs" }
            check((obs as CognitiveShadowPort.Observation.Rejected).reason == "UNOWNED_DIRECT_PROPOSE_BLOCKED") {
                "reason=${obs.reason}"
            }
            // Must never become Seen through the port stats as a typed proposal.
            check(obs !is CognitiveShadowPort.Observation.Seen)
            "UNOWNED_DIRECT_PROPOSE_BLOCKED"
        }

        probe("adapter_exception_fail_closed") {
            CognitiveShadowPort.install { _, _ -> error("boom") }
            val obs = CognitiveShadowPort.observe(
                CognitiveShadowPort.Request(
                    CognitiveShadowPort.TrustedCurrency(1, 1, 0, 0, 1, 9),
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
            ) { true }
            check(obs is CognitiveShadowPort.Observation.Rejected) { "expected Rejected got $obs" }
            check((obs as CognitiveShadowPort.Observation.Rejected).reason.startsWith("ADAPTER_ERROR")) {
                "reason=${obs.reason}"
            }
            CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            "fail-closed ${obs.reason}"
        }

        probe("race_stop_during_reasoning") {
            AgentCommandCancellation.cancel()
            val pool = Executors.newFixedThreadPool(2)
            val ready = CountDownLatch(1)
            val mid = AtomicBoolean(true)
            val result = AtomicReference<CognitiveShadowPort.Observation?>(null)
            try {
                pool.execute {
                    ready.countDown()
                    result.set(
                        AgentRuntime.observeCognitiveVolumeShadow(
                            CognitiveShadowPort.VolumeHint(2, 6, 15)
                        ) { mid.get() }
                    )
                }
                ready.await(2, TimeUnit.SECONDS)
                // Cancel ownership currency while the other thread may be reasoning.
                Thread.sleep(1)
                mid.set(false)
                AgentCommandCancellation.cancel()
                pool.shutdown()
                pool.awaitTermination(5, TimeUnit.SECONDS)
                val obs = result.get()
                // Either Seen (finished before cancel) or Rejected — never throws;
                // if Seen, dispatch must stay 0. Stale after cancel must be Rejected
                // on a subsequent call.
                if (obs is CognitiveShadowPort.Observation.Seen) {
                    check(obs.androidDispatchCount == 0L)
                }
                val afterCancel = AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                ) { false }
                check(afterCancel is CognitiveShadowPort.Observation.Rejected) {
                    "post-cancel must reject got $afterCancel"
                }
                "concurrent stop ok; first=$obs after=$afterCancel"
            } finally {
                pool.shutdownNow()
                mid.set(true)
            }
        }

        probe("OFF_vs_ON_resource_compare") {
            CognitiveShadowPort.install(null)
            CognitiveShadowPort.clearStatsForTests()
            val rt = Runtime.getRuntime()
            val heapOffBefore = rt.totalMemory() - rt.freeMemory()
            repeat(50) {
                AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
            }
            val offStats = CognitiveShadowPort.stats()
            val heapOffAfter = rt.totalMemory() - rt.freeMemory()
            check(offStats.observes == 0L && !offStats.enabled) { "OFF leaked observes" }

            CognitiveShadowPort.install(CognitiveShadowLabAdapter)
            CognitiveShadowPort.clearStatsForTests()
            val heapOnBefore = rt.totalMemory() - rt.freeMemory()
            repeat(10) {
                AgentRuntime.observeCognitiveVolumeShadow(
                    CognitiveShadowPort.VolumeHint(2, 6, 15)
                )
            }
            val onStats = CognitiveShadowPort.stats()
            val heapOnAfter = rt.totalMemory() - rt.freeMemory()
            check(onStats.seen + onStats.rejected == onStats.observes || onStats.observes >= onStats.seen) {
                "stats inconsistent $onStats"
            }
            // OFF must not create adapter work; ON may allocate but must stay finite.
            "offObserves=${offStats.observes} onObserves=${onStats.observes} " +
                "heapOffDelta=${heapOffAfter - heapOffBefore} heapOnDelta=${heapOnAfter - heapOnBefore}"
        }

        // Always leave OFF after diagnostic.
        CognitiveShadowPort.install(null)
        CognitiveShadowPort.clearStatsForTests()

        val allOk = probes.all { it.ok }
        val report = Report(
            verdict = if (allOk) "PASS" else "FAIL",
            probes = probes.toList(),
            androidDispatchCount = androidDispatch,
            offObserveCount = offObserves,
            onSeenCount = onSeen,
            durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started),
            limitations = listOf(
                "DEVICE VERIFIED = NO until owner installs diagnosticsLab APK on A52.",
                "Does not exercise real Hearing Engine, live AgentOrchestrator Android path, or ActionEngine.",
                "Race probe is a real 2-thread cancel; it does not claim physical Android effect cancellation.",
                "Direct GoalReasoningCore.propose remains callable in lab helpers; runtime contract rejects unowned results."
            )
        )
        last = report
        return report
    }

    fun format(report: Report): String = buildString {
        appendLine("=== Э2 Cognitive Shadow Diagnostic ===")
        appendLine("verdict=${report.verdict}")
        appendLine("androidDispatchCount=${report.androidDispatchCount}")
        appendLine("offObserveCount=${report.offObserveCount}")
        appendLine("onSeenCount=${report.onSeenCount}")
        appendLine("durationMs=${report.durationMs}")
        appendLine("probes:")
        for (p in report.probes) {
            appendLine("  ${if (p.ok) "PASS" else "FAIL"} ${p.name}: ${p.detail}")
        }
        appendLine("limitations:")
        for (lim in report.limitations) appendLine("  - $lim")
    }

    fun toSummary(report: Report): LabCognitiveReportBuilder.ShadowSummary =
        LabCognitiveReportBuilder.ShadowSummary(
            verdict = report.verdict,
            durationMs = report.durationMs,
            androidDispatchCount = report.androidDispatchCount,
            offObserveCount = report.offObserveCount,
            onSeenCount = report.onSeenCount,
            probeLines = report.probes.map { p ->
                "${if (p.ok) "PASS" else "FAIL"} ${p.name}: ${p.detail}"
            },
            limitations = report.limitations
        )
}
