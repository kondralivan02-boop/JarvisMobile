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
    TaskEvidenceLedger.begin(152)
    TaskEvidenceLedger.localResult(
        152, Action.Home, Result.failure(java.util.concurrent.CancellationException("cancelled"))
    )
    check(TaskEvidenceLedger.get(152)?.status == TaskEvidenceLedger.Status.CANCELLED)

    TaskEvidenceLedger.localResult(999, Action.SetFlashlight(true), Result.success("Flashlight on confirmed"))
    check(TaskEvidenceLedger.get(999) == null)

    val cloudTorch = ActionReceipt.fromExecution(
        ordinal = 1,
        action = Action.SetFlashlight(true),
        result = Result.success("Flashlight on confirmed")
    )
    check(cloudTorch.kind == ActionReceipt.Kind.SET_FLASHLIGHT)
    check(cloudTorch.evidence == VoiceTaskTrace.Evidence.STATE_CONFIRMED)

    val cloudHome = ActionReceipt.fromExecution(
        ordinal = 2,
        action = Action.Home,
        result = Result.success("Home OK")
    )
    check(cloudHome.kind == ActionReceipt.Kind.HOME)
    check(cloudHome.evidence == VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED)
    check(
        ActionReceipt.kindOf(
            Action.ComposeSmsNumber("+10000000000", "private text")
        ) == ActionReceipt.Kind.COMPOSE_SMS_NUMBER
    )

    check(
        TaskEvidenceLedger.classifyCloudReceipts(emptyList()) ==
            VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED
    )
    check(
        TaskEvidenceLedger.classifyCloudReceipts(listOf(cloudTorch)) ==
            VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED
    )
    check(
        TaskEvidenceLedger.classifyCloudReceipts(listOf(cloudTorch, cloudHome)) ==
            VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED
    )

    val cloudFailure = ActionReceipt.fromExecution(
        ordinal = 1,
        action = Action.Home,
        result = Result.failure(IllegalStateException("broken"))
    )
    val cloudBlocked = ActionReceipt.fromExecution(
        ordinal = 1,
        action = Action.Home,
        result = Result.failure(SecurityException("denied"))
    )
    val cloudCancelled = ActionReceipt.fromExecution(
        ordinal = 1,
        action = Action.Home,
        result = Result.failure(java.util.concurrent.CancellationException("cancelled"))
    )
    check(
        TaskEvidenceLedger.classifyCloudReceipts(listOf(cloudFailure)) ==
            VoiceTaskTrace.Evidence.FAILED
    )
    check(
        TaskEvidenceLedger.classifyCloudReceipts(listOf(cloudBlocked, cloudFailure)) ==
            VoiceTaskTrace.Evidence.BLOCKED
    )
    check(
        TaskEvidenceLedger.classifyCloudReceipts(listOf(cloudCancelled, cloudBlocked)) ==
            VoiceTaskTrace.Evidence.CANCELLED
    )

    val openApp = ActionReceipt.fromExecution(
        ordinal = 1,
        action = Action.OpenApp("Camera"),
        result = Result.success("App launch request sent for com.android.camera")
    )
    check(openApp.evidence == VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED)
    check(
        openApp.confirmedAfterObservation().evidence ==
            VoiceTaskTrace.Evidence.STATE_CONFIRMED
    )

    TaskEvidenceLedger.begin(153)
    TaskEvidenceLedger.route(153, TaskEvidenceLedger.Route.CLOUD)
    val cloudTaskEvidence = TaskEvidenceLedger.cloudResult(153, listOf(cloudTorch))
    check(cloudTaskEvidence == VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED)
    check(TaskEvidenceLedger.get(153)?.status == TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
    check(TaskEvidenceLedger.get(153)?.actionCount == 1)
    check(TaskEvidenceLedger.get(153)?.confirmedActionCount == 1)
    TaskEvidenceLedger.cloudResult(153, listOf(cloudFailure))
    check(TaskEvidenceLedger.get(153)?.status == TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)

    TaskEvidenceLedger.begin(154)
    TaskEvidenceLedger.route(154, TaskEvidenceLedger.Route.CLOUD)
    TaskEvidenceLedger.cloudResult(154, listOf(cloudTorch, cloudHome))
    check(TaskEvidenceLedger.get(154)?.actionCount == 2)
    check(TaskEvidenceLedger.get(154)?.confirmedActionCount == 1)
    check(TaskEvidenceLedger.diagnostic().contains("a=1/2"))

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
    // A successful dispatch is not an observation of the Android end-state.
    fun verify(action: Action, result: Result<String>, successReply: String) =
        CompletionVerifier.local(action, result, successReply)

    val torchOn = verify(
        Action.SetFlashlight(true), Result.success("Flashlight on confirmed"), "Фонарик включён."
    )
    check(torchOn.evidence == VoiceTaskTrace.Evidence.STATE_CONFIRMED)
    check(torchOn.reply == "Фонарик включён.")

    val torchOff = verify(
        Action.SetFlashlight(false), Result.success("Flashlight off confirmed"), "Фонарик выключен."
    )
    check(torchOff.evidence == VoiceTaskTrace.Evidence.STATE_CONFIRMED)
    check(torchOff.reply == "Фонарик выключен.")

    val fakeTorch = verify(
        Action.SetFlashlight(true), Result.success("Request sent"), "Фонарик включён."
    )
    check(fakeTorch.evidence == VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED)
    check(!fakeTorch.reply.contains("включён"))

    for (action in listOf(Action.Home, Action.Back, Action.Recents, Action.Notifications)) {
        val dispatch = verify(action, Result.success("Gesture completed"), "Готово.")
        check(dispatch.evidence == VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED)
        check(dispatch.reply.contains("не подтверждён"))
    }

    val volume = verify(
        Action.SetVolume(37), Result.success("Media volume 38% confirmed"), "Громкость изменена."
    )
    check(volume.evidence == VoiceTaskTrace.Evidence.STATE_CONFIRMED)
    check(volume.reply == "Громкость изменена.")

    val broken = verify(
        Action.SetFlashlight(false), Result.failure(IllegalStateException("broken")), "Готово."
    )
    check(broken.evidence == VoiceTaskTrace.Evidence.FAILED)
    check(broken.reply == "Не удалось выполнить действие.")

    val denied = verify(Action.Home, Result.failure(SecurityException("denied")), "Готово.")
    check(denied.evidence == VoiceTaskTrace.Evidence.BLOCKED)
    check(denied.reply == "Действие заблокировано.")
    val cancelled = verify(
        Action.Home,
        Result.failure(java.util.concurrent.CancellationException("cancelled")),
        "Готово."
    )
    check(cancelled.evidence == VoiceTaskTrace.Evidence.CANCELLED)
    check(cancelled.reply == "Команда отменена.")
    // A caller-provided success string is never trusted without verified evidence.
    val claimed = verify(Action.Home, Result.success("Home OK"), "Я точно всё сделал!")
    check(claimed.reply != "Я точно всё сделал!")
    println("CompletionVerifier PASS: confirmed, unverified, failure, denial, false-claim guard")

    println("TaskEvidenceLedgerTest PASS: proof gate, typed cloud receipts, cancellation, bounds, concurrency, latency samples")
}
