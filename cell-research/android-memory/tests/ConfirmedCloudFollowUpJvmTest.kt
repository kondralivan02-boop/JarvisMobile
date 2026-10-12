package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import java.util.UUID
import java.util.concurrent.CountDownLatch

/**
 * CELL-05.8 regression for a CLOUD command resumed through the original
 * native TaskEvidenceLedger.localResult() after user confirmation.
 * Compile with ACTUAL pinned Jarvis ledger/action sources via test_host.sh.
 */
object ConfirmedCloudFollowUpJvmTest {
    private val action = Action.SetFlashlight(true)
    private val verified = Result.success("Flashlight on confirmed")
    private val session = UUID.fromString("00000000-0000-0000-0000-000000000508")
    private const val NOW = 1_792_000_000_000L
    private var passed = 0
    private fun checkCase(name: String, body: () -> Unit) {
        TaskEvidenceLedger.resetForTest()
        body()
        passed++
        println("PASS: $name")
    }
    private fun begin(id: Long, route: TaskEvidenceLedger.Route, pending: Boolean = false) {
        TaskEvidenceLedger.begin(id)
        TaskEvidenceLedger.route(id, route)
        if (pending) TaskEvidenceLedger.pendingConfirmation(id)
    }
    private fun port(enabled: () -> Boolean = { true },
                     received: MutableList<VerifiedActionEvent>) =
        LabEvidenceReceiptPort(enabled = enabled, sink = {received.add(it)},
            sessionId = session, nowMs = {NOW})

    @JvmStatic fun main(args: Array<String>) {
        checkCase("confirmed CLOUD uses localResult exactly once and preserves CLOUD event provenance") {
            val events = mutableListOf<VerifiedActionEvent>()
            val p = port(received=events)
            begin(501, TaskEvidenceLedger.Route.CLOUD, pending=true)
            p.recordConfirmedCloudLocalResult(501, action, verified)
            val snapshot = TaskEvidenceLedger.get(501)!!
            check(snapshot.route == TaskEvidenceLedger.Route.CLOUD)
            check(snapshot.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)
            check(snapshot.hadConfirmation && snapshot.actionReceipts.total == 1)
            check(events.size == 1)
            check(events.single().route == RouteKind.CLOUD)
            check(events.single().evidence == EvidenceKind.STATE_CONFIRMED)
            check(events.single().action == ActionKind.SET_FLASHLIGHT)
        }
        checkCase("repeat confirmation receipt does not double count or publish") {
            val events = mutableListOf<VerifiedActionEvent>()
            val p = port(received=events)
            begin(502, TaskEvidenceLedger.Route.CLOUD, pending=true)
            p.recordConfirmedCloudLocalResult(502, action, verified)
            p.recordConfirmedCloudLocalResult(502, action, verified)
            check(TaskEvidenceLedger.get(502)?.actionReceipts?.total == 1)
            check(events.size == 1)
        }
        checkCase("old local port remains strict for a CLOUD-routed confirmation") {
            val events = mutableListOf<VerifiedActionEvent>()
            val p = port(received=events)
            begin(503, TaskEvidenceLedger.Route.CLOUD, pending=true)
            p.recordLocal(503, action, verified)
            check(events.isEmpty())
            check(TaskEvidenceLedger.get(503)?.actionReceipts?.total == 1)
        }
        checkCase("CLOUD RUNNING without pending confirmation cannot publish special event") {
            val events = mutableListOf<VerifiedActionEvent>()
            val p = port(received=events)
            begin(504, TaskEvidenceLedger.Route.CLOUD)
            p.recordConfirmedCloudLocalResult(504, action, verified)
            check(events.isEmpty())
            // Even a misuse of this research port must preserve localResult's
            // exact native status/accounting rather than silently reroute it.
            check(TaskEvidenceLedger.get(504)?.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(504)?.actionReceipts?.total == 1)
        }
        checkCase("LOCAL pending confirmation cannot be mislabeled CLOUD") {
            val events = mutableListOf<VerifiedActionEvent>()
            begin(505, TaskEvidenceLedger.Route.LOCAL, pending=true)
            port(received=events).recordConfirmedCloudLocalResult(505, action, verified)
            check(events.isEmpty())
            check(TaskEvidenceLedger.get(505)?.actionReceipts?.total == 1)
        }
        checkCase("cancelled CLOUD confirmation never becomes historical receipt") {
            val events = mutableListOf<VerifiedActionEvent>()
            begin(506, TaskEvidenceLedger.Route.CLOUD, pending=true)
            TaskEvidenceLedger.cancelled(506)
            port(received=events).recordConfirmedCloudLocalResult(506, action, verified)
            check(events.isEmpty())
            check(TaskEvidenceLedger.get(506)?.status == TaskEvidenceLedger.Status.CANCELLED)
            check(TaskEvidenceLedger.get(506)?.actionReceipts?.total == 0)
        }
        checkCase("unknown task produces no event") {
            val events = mutableListOf<VerifiedActionEvent>()
            port(received=events).recordConfirmedCloudLocalResult(507, action, verified)
            check(events.isEmpty())
            check(TaskEvidenceLedger.get(507) == null)
        }
        checkCase("OFF keeps original native ledger and never accesses optional sink") {
            val events = mutableListOf<VerifiedActionEvent>()
            begin(508, TaskEvidenceLedger.Route.CLOUD, pending=true)
            port(enabled={false},received=events).recordConfirmedCloudLocalResult(508, action, verified)
            check(events.isEmpty())
            check(TaskEvidenceLedger.get(508)?.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(508)?.actionReceipts?.total == 1)
        }
        checkCase("bad feature flag fails OFF and keeps native ledger") {
            begin(509, TaskEvidenceLedger.Route.CLOUD, pending=true)
            LabEvidenceReceiptPort(
                enabled={throw IllegalStateException("prefs unavailable")},
                sink={throw AssertionError("sink touched")}
            ).recordConfirmedCloudLocalResult(509, action, verified)
            check(TaskEvidenceLedger.get(509)?.actionReceipts?.total == 1)
        }
        checkCase("bad metadata clock fails OFF and retains native ledger") {
            begin(510, TaskEvidenceLedger.Route.CLOUD, pending=true)
            LabEvidenceReceiptPort(
                enabled={true}, nowMs={throw IllegalStateException("clock unavailable")},
                sink={throw AssertionError("sink touched")}
            ).recordConfirmedCloudLocalResult(510, action, verified)
            check(TaskEvidenceLedger.get(510)?.actionReceipts?.total == 1)
        }
        checkCase("unsupported Android action is counted but excluded from memory") {
            val events = mutableListOf<VerifiedActionEvent>()
            begin(511, TaskEvidenceLedger.Route.CLOUD, pending=true)
            port(received=events).recordConfirmedCloudLocalResult(511, Action.Home, Result.success("ok"))
            check(events.isEmpty())
            check(TaskEvidenceLedger.get(511)?.actionReceipts?.total == 1)
        }
        checkCase("ordinary cloud action receipt remains non-terminal") {
            val events = mutableListOf<VerifiedActionEvent>()
            begin(512, TaskEvidenceLedger.Route.CLOUD)
            port(received=events).recordCloudAction(512, action, verified)
            check(events.size == 1)
            check(TaskEvidenceLedger.get(512)?.status == TaskEvidenceLedger.Status.RUNNING)
            check(TaskEvidenceLedger.get(512)?.actionReceipts?.total == 1)
        }
        checkCase("parallel cancellation versus confirmed result cannot create late memory") {
            val events = java.util.Collections.synchronizedList(mutableListOf<VerifiedActionEvent>())
            val p = LabEvidenceReceiptPort(enabled={true},sink={events.add(it)},
                sessionId=session,nowMs={NOW})
            repeat(48) { index ->
                TaskEvidenceLedger.resetForTest()
                events.clear()
                val id = 600L + index
                begin(id, TaskEvidenceLedger.Route.CLOUD, pending=true)
                val go = CountDownLatch(1)
                val submit = Thread { go.await(); p.recordConfirmedCloudLocalResult(id,action,verified) }
                val cancel = Thread { go.await(); TaskEvidenceLedger.cancelled(id) }
                submit.start(); cancel.start(); go.countDown()
                submit.join(2000); cancel.join(2000)
                check(!submit.isAlive && !cancel.isAlive)
                val snapshot = TaskEvidenceLedger.get(id)!!
                if (snapshot.status == TaskEvidenceLedger.Status.CANCELLED) {
                    check(snapshot.actionReceipts.total == 0 && events.isEmpty())
                } else {
                    check(snapshot.status == TaskEvidenceLedger.Status.STATE_CONFIRMED)
                    check(snapshot.actionReceipts.total == 1 && events.size == 1)
                }
            }
        }
        println("CELL-05.8 confirmed cloud follow-up: $passed PASS")
    }
}
