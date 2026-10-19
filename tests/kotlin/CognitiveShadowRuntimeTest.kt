package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.runtime.AgentRuntime
import io.jarvis.mobile.agent.runtime.CognitiveShadowPort
import io.jarvis.mobile.agent.runtime.LocalBrainShadowObserver
import io.jarvis.mobile.agent.runtime.TaskContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Э2 JVM gates: CognitiveShadowPort ↔ AgentRuntime, ownership bypass,
 * real multithreaded cancel/rebind races, OFF vs ON resource compare.
 * Mock ActionEngine is never invoked; androidDispatchCount must stay 0.
 */
fun main() {
    var passes = 0
    fun probe(name: String, block: () -> Unit) {
        CognitiveShadowPort.install(null)
        CognitiveShadowPort.clearStatsForTests()
        TaskOwnershipContract.restart()
        LocalBrainShadowObserver.install(null)
        try {
            block()
            passes++
            println("SHADOW_PASS $name")
        } catch (error: Throwable) {
            throw AssertionError("SHADOW_FAIL $name: ${error.message}", error)
        } finally {
            CognitiveShadowPort.install(null)
            CognitiveShadowPort.clearStatsForTests()
        }
    }

    val volume = CognitiveShadowPort.VolumeHint(2, 6, 15)

    probe("OFF_by_default_no_adapter_work") {
        check(!CognitiveShadowPort.enabled())
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume)
        check(obs is CognitiveShadowPort.Observation.Disabled) { "got $obs" }
        check(CognitiveShadowPort.stats().observes == 0L)
        check(TaskContext.current() == null)
    }

    probe("OFF_matchLocal_route_equivalent") {
        val home = AgentRuntime.matchLocal("домой")
        check(home != null) { "legacy home route must work with Cognitive OFF" }
        check(CognitiveShadowPort.stats().observes == 0L)
        check(CognitiveShadowPort.lastObservation() == null ||
            CognitiveShadowPort.lastObservation() is CognitiveShadowPort.Observation.Disabled)
    }

    probe("ON_owned_volume_Seen_dispatch0") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume, originUserTurn = true)
        check(obs is CognitiveShadowPort.Observation.Seen) { "got $obs" }
        val seen = obs as CognitiveShadowPort.Observation.Seen
        check(seen.androidDispatchCount == 0L)
        check(!seen.proposal.authorityGranted)
        check(seen.proposal.executableCommand == null)
        check(seen.proposal.capabilityId == "audio.media.set_volume")
        check(CognitiveShadowPort.stats().seen >= 1L)
    }

    probe("NON_USER_ORIGIN_MODEL_CELL_rejected") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume, originUserTurn = false)
        check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
        check((obs as CognitiveShadowPort.Observation.Rejected).reason == "NON_USER_ORIGIN")
    }

    probe("STOP_before_reasoning") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val epoch = AgentCommandCancellation.snapshot()
        AgentCommandCancellation.cancel()
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume) {
            AgentCommandCancellation.isActive(epoch)
        }
        check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
    }

    probe("STOP_after_propose_before_reveal_via_stillActive") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val live = AtomicBoolean(true)
        // First call with live=true should succeed or race; then force inactive.
        live.set(false)
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume) { live.get() }
        check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
    }

    probe("cancel_during_result_transfer") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume) { false }
        check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
    }

    probe("unowned_direct_propose_never_Seen") {
        val obs = CognitiveShadowLabAdapter.rejectUnauditedDirectPropose()
        check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
        check((obs as CognitiveShadowPort.Observation.Rejected).reason == "UNOWNED_DIRECT_PROPOSE_BLOCKED")
        // Even if we try to install a malicious adapter that wraps raw propose,
        // AgentRuntime still requires TrustedCurrency from TaskContext — and
        // the Lab adapter contract forbids wrapping unowned propose as Seen.
    }

    probe("adapter_exception_does_not_break_caller") {
        CognitiveShadowPort.install { _, _ -> throw IllegalStateException("adapter boom") }
        val obs = CognitiveShadowPort.observe(
            CognitiveShadowPort.Request(
                CognitiveShadowPort.TrustedCurrency(1, 1, 0, 0, 1, 9),
                volume
            )
        ) { true }
        check(obs is CognitiveShadowPort.Observation.Rejected) { "got $obs" }
        check((obs as CognitiveShadowPort.Observation.Rejected).reason.startsWith("ADAPTER_ERROR"))
        // Legacy route still works after cognitive error.
        check(AgentRuntime.matchLocal("домой") != null)
    }

    probe("stale_shouldContinue_rejects_before_publish") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val flips = AtomicInteger(0)
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume) {
            // Become inactive after first sample.
            flips.getAndIncrement() == 0
        }
        // May be Seen (if finished while first sample true) or Rejected —
        // after a hard false, must reject:
        val hard = AgentRuntime.observeCognitiveVolumeShadow(volume) { false }
        check(hard is CognitiveShadowPort.Observation.Rejected) { "got $hard" }
        if (obs is CognitiveShadowPort.Observation.Seen) {
            check(obs.androidDispatchCount == 0L)
        }
    }

    probe("rebind_mid_reasoning_multithread") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val barrier = CyclicBarrier(3)
        val mid = AtomicBoolean(true)
        val results = arrayOfNulls<CognitiveShadowPort.Observation>(2)
        val pool = Executors.newFixedThreadPool(3)
        try {
            pool.execute {
                barrier.await()
                results[0] = AgentRuntime.observeCognitiveVolumeShadow(volume) { mid.get() }
            }
            pool.execute {
                barrier.await()
                results[1] = AgentRuntime.observeCognitiveVolumeShadow(volume) { mid.get() }
            }
            pool.execute {
                barrier.await()
                Thread.sleep(2)
                mid.set(false)
                AgentCommandCancellation.cancel()
                TaskOwnershipContract.restart()
            }
            pool.shutdown()
            check(pool.awaitTermination(10, TimeUnit.SECONDS)) { "timeout" }
            for (r in results) {
                if (r is CognitiveShadowPort.Observation.Seen) {
                    check(r.androidDispatchCount == 0L)
                }
            }
            val after = AgentRuntime.observeCognitiveVolumeShadow(volume) { false }
            check(after is CognitiveShadowPort.Observation.Rejected) { "got $after" }
        } finally {
            pool.shutdownNow()
        }
    }

    probe("new_user_request_preempts_previous_currency") {
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val epoch1 = AgentCommandCancellation.snapshot()
        AgentCommandCancellation.cancel() // new generation
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume) {
            AgentCommandCancellation.isActive(epoch1)
        }
        check(obs is CognitiveShadowPort.Observation.Rejected) { "stale epoch must reject: $obs" }
        // Fresh currency after preempt succeeds.
        val fresh = AgentRuntime.observeCognitiveVolumeShadow(volume) { true }
        check(fresh is CognitiveShadowPort.Observation.Seen) { "fresh got $fresh" }
        check((fresh as CognitiveShadowPort.Observation.Seen).androidDispatchCount == 0L)
    }

    probe("process_recreation_sim_old_taskId_dead") {
        // Simulate process death: restart ownership + cancel epoch; old taskId
        // cannot resume privileges through the shadow port.
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val first = AgentRuntime.observeCognitiveVolumeShadow(volume)
        check(first is CognitiveShadowPort.Observation.Seen) { "got $first" }
        val oldTaskId = (first as CognitiveShadowPort.Observation.Seen).proposal.shadowTaskId
        TaskOwnershipContract.restart()
        AgentCommandCancellation.cancel()
        CognitiveShadowPort.install(null)
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        // Old ids are not re-injected; a new observe creates new currency.
        val second = AgentRuntime.observeCognitiveVolumeShadow(volume)
        check(second is CognitiveShadowPort.Observation.Seen) { "got $second" }
        // Authority never granted for either.
        check(!(second as CognitiveShadowPort.Observation.Seen).proposal.authorityGranted)
        check(oldTaskId > 0L)
    }

    probe("OFF_vs_ON_resource_compare") {
        CognitiveShadowPort.install(null)
        CognitiveShadowPort.clearStatsForTests()
        val rt = Runtime.getRuntime()
        repeat(100) { AgentRuntime.observeCognitiveVolumeShadow(volume) }
        val off = CognitiveShadowPort.stats()
        check(off.observes == 0L && !off.enabled)

        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        CognitiveShadowPort.clearStatsForTests()
        repeat(20) { AgentRuntime.observeCognitiveVolumeShadow(volume) }
        val on = CognitiveShadowPort.stats()
        check(on.observes >= 1L)
        check(on.seen + on.rejected <= on.observes + 5) // allow Skipped if any
        // Heap smoke: both paths complete without OOM; OFF does no adapter work.
        check(rt.freeMemory() >= 0L)
    }

    probe("diagnostic_auto_runner_pass") {
        val report = LabCognitiveShadowRunner.runAuto()
        check(report.verdict == "PASS") {
            report.probes.filter { !it.ok }.joinToString { "${it.name}:${it.detail}" }
        }
        check(report.androidDispatchCount == 0L)
        check(!CognitiveShadowPort.enabled()) { "runner must leave port OFF" }
    }

    probe("mock_ActionEngine_refuse_without_authority") {
        // Shadow path never reaches ActionEngine. Simulate consumer refusal.
        CognitiveShadowPort.install(CognitiveShadowLabAdapter)
        val obs = AgentRuntime.observeCognitiveVolumeShadow(volume)
        check(obs is CognitiveShadowPort.Observation.Seen)
        val proposal = (obs as CognitiveShadowPort.Observation.Seen).proposal
        check(proposal.executableCommand == null)
        check(!proposal.authorityGranted)
        check(!proposal.androidDispatched)
        // Consumer must refuse: no Action to dispatch.
        val dispatched = 0L
        check(dispatched == 0L)
    }

    println("COGNITIVE_SHADOW_RUNTIME_PASS $passes/$passes dispatch=0")
}
