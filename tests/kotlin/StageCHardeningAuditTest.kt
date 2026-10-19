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

    val goal = GoalReasoningCore.Goal(setOf(GoalReasoningCore.Fact("audio.media.volume.index", "4")))
    val capability = GoalReasoningCore.Capability(
        "audio.media.set_volume",
        setOf(
            GoalReasoningCore.Fact("audio.media.volume.index", "6"),
            GoalReasoningCore.Fact("audio.media.volume.max", "15")
        ),
        setOf(GoalReasoningCore.Fact("audio.media.volume.index", "4")),
        setOf("audio.media.volume.index")
    )
    fun world() = GoalReasoningCore.World(9, listOf(
        GoalReasoningCore.Observation(
            GoalReasoningCore.Fact("audio.media.volume.index", "6"), 10_000,
            GoalReasoningCore.Source.DEVICE_ADAPTER
        ),
        GoalReasoningCore.Observation(
            GoalReasoningCore.Fact("audio.media.volume.max", "15"), 10_000,
            GoalReasoningCore.Source.DEVICE_ADAPTER
        )
    ))
    fun liveOf(b: TaskOwnershipContract.Binding, cancel: Long = b.identity.cancellationEpoch) =
        TaskOwnedReasoningGate.LiveState(
            true,
            b.identity.sessionGeneration,
            b.identity.requestGeneration,
            cancel,
            b.identity.meaningRevision,
            b.identity.worldEpoch
        )
    fun ownedOf(b: TaskOwnershipContract.Binding) = TaskOwnedReasoningGate.OwnedBinding(
        b, goal, capability, b.identity.shadowTaskId, b.identity.cognitiveTaskId,
        b.identity.meaningRevision
    )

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
        check(!first.current(true, 4, 11, 7, 1, 9)) {
            "stale binding revived after restart"
        }
        check(second.current(true, 4, 11, 7, 1, 9))
    }

    probe("stale OwnedProposal must not remain acceptable after cancel") {
        val b = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        val proposed = TaskOwnedReasoningGate.proposeIfOwned(ownedOf(b), liveOf(b), world(), 10_000)
        check(proposed is TaskOwnedReasoningGate.Verdict.OwnedProposal) { "setup propose failed $proposed" }
        TaskOwnershipContract.cancel(b)
        val accepted = TaskOwnedReasoningGate.acceptIfOwned(
            proposed as TaskOwnedReasoningGate.Verdict.OwnedProposal, liveOf(b)
        )
        check(accepted == TaskOwnedReasoningGate.Verdict.Rejected(
            TaskOwnedReasoningGate.Rejection.NO_OWNER
        )) { "acceptIfOwned after cancel: $accepted" }
    }

    probe("propose must re-sample live state after reasoning") {
        val b = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        val cancelEpoch = AtomicLong(b.identity.cancellationEpoch)
        val result = TaskOwnedReasoningGate.proposeIfOwned(
            ownedOf(b),
            {
                TaskOwnedReasoningGate.LiveState(
                    true, 4, 11, cancelEpoch.get(), 1, 9
                ).also {
                    // Simulate STOP between the pre- and post-propose samples.
                    cancelEpoch.compareAndSet(b.identity.cancellationEpoch, b.identity.cancellationEpoch + 1)
                }
            },
            world(),
            10_000
        )
        check(result == TaskOwnedReasoningGate.Verdict.Rejected(
            TaskOwnedReasoningGate.Rejection.CANCELLED_DURING_REASONING
        )) { "STOP during reasoning expected CANCELLED_DURING_REASONING got $result" }
    }

    probe("rebind rejects previous propose and accept") {
        val first = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        val firstPlan = TaskOwnedReasoningGate.proposeIfOwned(ownedOf(first), liveOf(first), world(), 10_000)
            as TaskOwnedReasoningGate.Verdict.OwnedProposal
        val second = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 2, 10)
        val stalePropose = TaskOwnedReasoningGate.proposeIfOwned(ownedOf(first), liveOf(first), world(), 10_000)
        check(stalePropose is TaskOwnedReasoningGate.Verdict.Rejected) { "stale propose after rebind: $stalePropose" }
        val staleAccept = TaskOwnedReasoningGate.acceptIfOwned(firstPlan, liveOf(first))
        check(staleAccept is TaskOwnedReasoningGate.Verdict.Rejected) { "stale accept after rebind: $staleAccept" }
        check(second.current(true, 4, 11, 7, 2, 10))
        check(!first.current(true, 4, 11, 7, 1, 9))
    }

    probe("cancel rejects subsequent propose") {
        val b = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        TaskOwnershipContract.cancel(b)
        val rejected = TaskOwnedReasoningGate.proposeIfOwned(ownedOf(b), liveOf(b), world(), 10_000)
        check(rejected == TaskOwnedReasoningGate.Verdict.Rejected(TaskOwnedReasoningGate.Rejection.NO_OWNER))
    }

    probe("cancel of superseded binding does not clear the new owner") {
        val first = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
        val second = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 2, 10)
        TaskOwnershipContract.cancel(first)
        check(TaskOwnershipContract.liveOwner()?.identity?.ownerGeneration ==
            second.identity.ownerGeneration) {
            "cancel(old) cleared the new live owner"
        }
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
        check(currentCount == 1) {
            "concurrent live owners=$currentCount liveGen=${live.identity.ownerGeneration}"
        }
    }

    probe("concurrent cancel during propose rejects") {
        repeat(40) {
            TaskOwnershipContract.restart()
            val b = TaskOwnershipContract.issue(101, 202, 303, 4, 11, 7, 1, 9)
            val barrier = CyclicBarrier(2)
            val result = AtomicReference<TaskOwnedReasoningGate.Verdict?>(null)
            val proposer = Thread {
                barrier.await(2, TimeUnit.SECONDS)
                result.set(TaskOwnedReasoningGate.proposeIfOwned(ownedOf(b), { liveOf(b) }, world(), 10_000))
            }
            val canceller = Thread {
                barrier.await(2, TimeUnit.SECONDS)
                TaskOwnershipContract.cancel(b)
            }
            proposer.start(); canceller.start()
            proposer.join(); canceller.join()
            val verdict = checkNotNull(result.get())
            if (verdict is TaskOwnedReasoningGate.Verdict.OwnedProposal) {
                check(TaskOwnershipContract.liveOwner()?.identity?.ownerGeneration ==
                    b.identity.ownerGeneration) {
                    "owned proposal survived concurrent cancel that cleared the live owner"
                }
                val accepted = TaskOwnedReasoningGate.acceptIfOwned(verdict) { liveOf(b) }
                check(accepted is TaskOwnedReasoningGate.Verdict.OwnedProposal ||
                    accepted is TaskOwnedReasoningGate.Verdict.Rejected) {
                    "accept path broken: $accepted"
                }
                if (TaskOwnershipContract.liveOwner() == null) {
                    check(accepted is TaskOwnedReasoningGate.Verdict.Rejected) {
                        "acceptIfOwned must reject after cancel, got $accepted"
                    }
                }
            } else {
                check(verdict is TaskOwnedReasoningGate.Verdict.Rejected)
            }
        }
    }

    println("HARDEN_AUDIT_SUMMARY passes=$passes failures=$failures")
    check(failures == 0) { "stage-c hardening audit failures=$failures" }
    println("STAGE_C_HARDENING_AUDIT_PASS")
}
