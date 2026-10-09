package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.diagnostics.VoiceTaskTrace

fun main() {
    TaskEvidenceLedger.resetForTest()
    TaskEvidenceLedger.begin(1)
    TaskEvidenceLedger.route(1, TaskEvidenceLedger.Route.LOCAL)
    check(TaskEvidenceLedger.get(1)?.status == TaskEvidenceLedger.Status.RUNNING)
    TaskEvidenceLedger.localResult(1, Action.SetFlashlight(false), Result.success("Flashlight off confirmed"))
    check(TaskEvidenceLedger.get(1)?.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)
    check(TaskEvidenceLedger.get(1)?.evidence == VoiceTaskTrace.Evidence.STATE_CONFIRMED)
    check((TaskEvidenceLedger.get(1)?.durationMs ?: -1) >= 0L)
    check(TaskEvidenceLedger.get(1)?.startedAtMs != null)
    TaskEvidenceLedger.failed(1)
    check(TaskEvidenceLedger.get(1)?.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)

    TaskEvidenceLedger.begin(2)
    TaskEvidenceLedger.route(2, TaskEvidenceLedger.Route.LOCAL)
    TaskEvidenceLedger.localResult(2, Action.Home, Result.success("Home OK"))
    check(TaskEvidenceLedger.get(2)?.status == TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)

    TaskEvidenceLedger.begin(3)
    TaskEvidenceLedger.route(3, TaskEvidenceLedger.Route.CLOUD)
    TaskEvidenceLedger.modelReturned(3)
    check(TaskEvidenceLedger.get(3)?.status == TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
    TaskEvidenceLedger.localResult(3, Action.SetFlashlight(true), Result.success("Flashlight on confirmed"))
    check(TaskEvidenceLedger.get(3)?.status == TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
    check(TaskEvidenceLedger.latencyDiagnostic().contains("local_n=2"))
    check(TaskEvidenceLedger.latencyDiagnostic().contains("cloud_n=1"))
    check(TaskEvidenceLedger.latencyDiagnostic().contains("p50_ms="))
    check(TaskEvidenceLedger.latencyDiagnostic().contains("p90_ms="))

    TaskEvidenceLedger.begin(4)
    TaskEvidenceLedger.pendingConfirmation(4)
    check(TaskEvidenceLedger.get(4)?.status == TaskEvidenceLedger.Status.WAITING_CONFIRMATION)
    check(TaskEvidenceLedger.get(4)?.durationMs == null)
    TaskEvidenceLedger.localResult(4, Action.SetFlashlight(true), Result.success("Flashlight on confirmed"))
    check(TaskEvidenceLedger.get(4)?.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)
    check(TaskEvidenceLedger.get(4)?.hadConfirmation == true)
    check(TaskEvidenceLedger.latencyDiagnostic().contains("local_n=2"))

    TaskEvidenceLedger.begin(5)
    TaskEvidenceLedger.cancelled(5)
    val cancelledDuration = TaskEvidenceLedger.get(5)?.durationMs
    check(cancelledDuration != null && cancelledDuration >= 0L)
    TaskEvidenceLedger.localResult(5, Action.SetFlashlight(false), Result.success("Flashlight off confirmed"))
    check(TaskEvidenceLedger.get(5)?.status == TaskEvidenceLedger.Status.CANCELLED)
    check(TaskEvidenceLedger.get(5)?.durationMs == cancelledDuration)

    TaskEvidenceLedger.begin(6)
    TaskEvidenceLedger.blocked(6)
    check(TaskEvidenceLedger.get(6)?.status == TaskEvidenceLedger.Status.BLOCKED)
    TaskEvidenceLedger.begin(7)
    TaskEvidenceLedger.failed(7)
    check(TaskEvidenceLedger.get(7)?.status == TaskEvidenceLedger.Status.FAILED)
    TaskEvidenceLedger.begin(8)
    TaskEvidenceLedger.localResult(8, Action.SetFlashlight(false), Result.failure(IllegalStateException("broken")))
    check(TaskEvidenceLedger.get(8)?.status == TaskEvidenceLedger.Status.FAILED)
    TaskEvidenceLedger.begin(151)
    TaskEvidenceLedger.localResult(151, Action.Home, Result.failure(SecurityException("denied")))
    check(TaskEvidenceLedger.get(151)?.status == TaskEvidenceLedger.Status.BLOCKED)
    TaskEvidenceLedger.begin(8)
    check(TaskEvidenceLedger.get(8)?.status == TaskEvidenceLedger.Status.FAILED)

    TaskEvidenceLedger.localResult(999, Action.SetFlashlight(true), Result.success("Flashlight on confirmed"))
    check(TaskEvidenceLedger.get(999) == null)

    for (id in 9L..150L) TaskEvidenceLedger.begin(id)
    check(TaskEvidenceLedger.recent(100).size == 32)
    check(TaskEvidenceLedger.get(1) == null)
    check(TaskEvidenceLedger.recent(-2).isEmpty())
    check(TaskEvidenceLedger.diagnostic().length < 600)
    val gate = java.util.concurrent.CountDownLatch(1)
    val failures = java.util.concurrent.atomic.AtomicInteger(0)
    val workers = (0..3).map { worker ->
        Thread {
            try {
                gate.await()
                repeat(60) { n ->
                    val id = (worker * 1000L) + n + 1000L
                    TaskEvidenceLedger.begin(id)
                    TaskEvidenceLedger.route(id, TaskEvidenceLedger.Route.LOCAL)
                    TaskEvidenceLedger.localResult(id, Action.SetFlashlight(true), Result.success("Flashlight on confirmed"))
                }
            } catch (_: Throwable) {
                failures.incrementAndGet()
            }
        }.also { it.start() }
    }
    gate.countDown()
    workers.forEach { it.join() }
    check(failures.get() == 0)
    check(TaskEvidenceLedger.recent(500).size == 32)
    check(TaskEvidenceLedger.latencyDiagnostic().contains("p50_ms="))
    println("TaskEvidenceLedgerTest PASS: proof gate, cancellation, bounds, concurrency, latency samples")
}
