package io.jarvis.mobile.agent.runtime.cognitive

import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Hardening probes for Stage C ownership / owned reasoning. */
fun main() {
    var failures = 0
    var passes = 0
    fun probe(name: String, block: () -> Unit) {
        TaskOwnershipContract.restart()
        try {
            block()
            passes++
            println("HARDEN_PASS $name")
        } catch (error: Throwable) {
            failures++
            println("HARDEN_FAIL $name: ${error.message}")
        }
    }

    val now = 10_000L
    val obs = listOf(
        GoalReasoningCore.Observation(
            GoalReasoningCore.Fact("audio.media.volume.index", "6"), now,
            GoalReasoningCore.Source.DEVICE_ADAPTER
        ),
        GoalReasoningCore.Observation(
            GoalReasoningCore.Fact("audio.media.volume.max", "15"), now,
            GoalReasoningCore.Source.DEVICE_ADAPTER
        )
    )
    fun world() = GoalReasoningCore.World(9, obs)
    val cog = TaskContinuityBridge.CognitiveRef(7000, 901, 3, 5, 9)
    fun cont(request: Long = 11) = TaskContinuityBridge.inspect(
        TaskContinuityBridge.Input(
            TaskContinuityBridge.ShadowRef(101, request, 5, 2, TaskContinuityBridge.MeaningOrigin.USER_TURN),
            cog, 5, 3, request, 2, TaskContinuityBridge.ResultRef(null, null, false), true
        )
    ) as TaskContinuityBridge.Verdict.Continuity
    fun cand(c: TaskContinuityBridge.Verdict.Continuity) = CognitiveVolumeMeaningPort.inspect(
        CognitiveVolumeMeaningPort.Input(
            c,
            CognitiveVolumeMeaningPort.MeaningFields(2, emptyList(), emptySet(), emptyList(), emptySet()),
            world(), now,
            CognitiveVolumeMeaningPort.LiveState(true, 5, 3, c.shadow.requestGeneration, 2)
        )
    ) as CognitiveVolumeMeaningPort.Verdict.Candidate
    fun liveOf(b: TaskOwnershipContract.Binding, cancel: Long = b.identity.cancellationEpoch) =
        TaskOwnedReasoningGate.LiveState(
            true, b.identity.sessionGeneration, b.identity.requestGeneration,
            cancel, b.identity.meaningRevision, b.identity.worldEpoch
        )
    fun bound(request: Long = 11): TaskOwnedReasoningGate.OwnedBinding {
        val c = cont(request)
        return (TaskOwnedReasoningGate.bindOwnership(c, cand(c), TaskOwnershipContract.production) as TaskOwnedReasoningGate.BindVerdict.Bound).owned
    }

    probe("authority stays closed") {
        val b = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        check(!b.authorityGranted && !TaskOwnershipContract.LIVE_INTEGRATION_ENABLED &&
            !TaskOwnedReasoningGate.LIVE_INTEGRATION_ENABLED)
    }

    probe("restart must not reuse ownerGeneration for a stale binding") {
        val first = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        val firstGen = first.identity.ownerGeneration
        TaskOwnershipContract.restart()
        val second = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        check(first.identity.ownerGeneration != second.identity.ownerGeneration) {
            "ownerGeneration reused after restart: first=$firstGen second=${second.identity.ownerGeneration}"
        }
        check(!first.current(true, 4, 11, 7, 1, 9))
        check(second.current(true, 4, 11, 7, 1, 9))
    }

    probe("stale OwnedProposal must not remain revealable after cancel") {
        val owned = bound()
        val proposed = TaskOwnedReasoningGate.proposeIfOwned(owned, { liveOf(owned.binding) }, world(), 10_000)
        check(proposed is TaskOwnedReasoningGate.Verdict.OwnedProposal)
        TaskOwnershipContract.cancel(owned.binding)
        val revealed = TaskOwnedReasoningGate.revealIfOwned(
            proposed as TaskOwnedReasoningGate.Verdict.OwnedProposal, { liveOf(owned.binding) }
        )
        check(revealed == TaskOwnedReasoningGate.RevealVerdict.Rejected(
            TaskOwnedReasoningGate.Rejection.NO_OWNER
        )) { "revealIfOwned after cancel: $revealed" }
    }

    probe("propose must re-sample live state after reasoning") {
        val owned = bound()
        val cancelEpoch = AtomicLong(owned.binding.identity.cancellationEpoch)
        val result = TaskOwnedReasoningGate.proposeIfOwned(
            owned,
            {
                TaskOwnedReasoningGate.LiveState(true, 3, 11, cancelEpoch.get(), 2, 9).also {
                    cancelEpoch.compareAndSet(
                        owned.binding.identity.cancellationEpoch,
                        owned.binding.identity.cancellationEpoch + 1
                    )
                }
            },
            world(),
            10_000
        )
        check(result == TaskOwnedReasoningGate.Verdict.Rejected(
            TaskOwnedReasoningGate.Rejection.CANCELLED_DURING_REASONING
        )) { "got $result" }
    }

    probe("rebind rejects previous propose and reveal") {
        val first = bound()
        val firstPlan = TaskOwnedReasoningGate.proposeIfOwned(first, { liveOf(first.binding) }, world(), 10_000)
            as TaskOwnedReasoningGate.Verdict.OwnedProposal
        val second = bound()
        val stalePropose = TaskOwnedReasoningGate.proposeIfOwned(first, { liveOf(first.binding) }, world(), 10_000)
        check(stalePropose is TaskOwnedReasoningGate.Verdict.Rejected)
        val staleReveal = TaskOwnedReasoningGate.revealIfOwned(firstPlan, { liveOf(first.binding) })
        check(staleReveal is TaskOwnedReasoningGate.RevealVerdict.Rejected)
        check(second.binding.current(true, 3, 11, 5, 2, 9))
        check(!first.binding.current(true, 3, 11, 5, 2, 9))
    }

    probe("cancel rejects subsequent propose") {
        val owned = bound()
        TaskOwnershipContract.cancel(owned.binding)
        val rejected = TaskOwnedReasoningGate.proposeIfOwned(owned, { liveOf(owned.binding) }, world(), 10_000)
        check(rejected == TaskOwnedReasoningGate.Verdict.Rejected(TaskOwnedReasoningGate.Rejection.NO_OWNER))
    }

    probe("cancel of superseded binding does not clear the new owner") {
        val first = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        val second = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 2, 10)
        TaskOwnershipContract.cancel(first)
        check(TaskOwnershipContract.liveOwner() === second)
    }

    probe("concurrent issue leaves exactly one live owner") {
        val barrier = CyclicBarrier(8)
        val bindings = java.util.Collections.synchronizedList(mutableListOf<TaskOwnershipContract.Binding>())
        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
        val workers = List(8) { i ->
            Thread {
                try {
                    barrier.await(2, TimeUnit.SECONDS)
                    bindings.add(TaskOwnershipContract.issue(
                        1000L + i, 2000L + i, 3000L + i, 4, 11, 7, 1, 9
                    ))
                } catch (error: Throwable) {
                    errors.add(error.message ?: error.javaClass.simpleName)
                }
            }
        }
        workers.forEach { it.start() }
        workers.forEach { it.join() }
        check(errors.isEmpty()) { "concurrent issue errors $errors" }
        val live = checkNotNull(TaskOwnershipContract.liveOwner())
        val currentCount = bindings.count { it.current(true, 4, 11, 7, 1, 9) }
        check(currentCount == 1) { "concurrent live owners=$currentCount" }
        check(bindings.any { it === live })
    }

    probe("concurrent cancel during propose rejects") {
        repeat(40) {
            TaskOwnershipContract.restart()
            val owned = bound()
            val barrier = CyclicBarrier(2)
            val result = AtomicReference<TaskOwnedReasoningGate.Verdict?>(null)
            val proposer = Thread {
                barrier.await(2, TimeUnit.SECONDS)
                result.set(TaskOwnedReasoningGate.proposeIfOwned(owned, { liveOf(owned.binding) }, world(), 10_000))
            }
            val canceller = Thread {
                barrier.await(2, TimeUnit.SECONDS)
                TaskOwnershipContract.cancel(owned.binding)
            }
            proposer.start(); canceller.start()
            proposer.join(); canceller.join()
            val verdict = checkNotNull(result.get())
            if (verdict is TaskOwnedReasoningGate.Verdict.OwnedProposal) {
                check(TaskOwnershipContract.liveOwner() === owned.binding)
            } else {
                check(verdict is TaskOwnedReasoningGate.Verdict.Rejected)
            }
        }
    }

    probe("frozen LiveState overload is not a public entry point") {
        val overloads = TaskOwnedReasoningGate::class.java.methods.filter { it.name == "proposeIfOwned" }
        check(overloads.all { m ->
            m.parameterTypes.getOrNull(1)?.let { param ->
                Function0::class.java.isAssignableFrom(param) ||
                    param.name.contains("Function")
            } == true
        }) { "frozen LiveState overload still public: ${overloads.map { it.parameterTypes.toList() }}" }
    }

    println("HARDEN_AUDIT_SUMMARY passes=$passes failures=$failures")
    check(failures == 0) { "stage-c hardening audit failures=$failures" }
    println("STAGE_C_HARDENING_AUDIT_PASS")
}
