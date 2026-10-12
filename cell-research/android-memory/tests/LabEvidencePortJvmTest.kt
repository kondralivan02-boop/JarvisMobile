package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import io.jarvis.mobile.diagnostics.VoiceTaskTrace
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Actual pinned Jarvis ledger, no mocked Action/Ledger/Evidence classes. */
object LabEvidencePortJvmTest {
    private var passed = 0
    private val session = UUID.fromString("00000000-0000-0000-0000-000000001053")
    private val torch = Action.SetFlashlight(true)
    private val confirmed = Result.success("Flashlight on confirmed")
    private val now = 1_792_000_000_000L

    private fun checkCase(name: String, test: () -> Unit) {
        TaskEvidenceLedger.resetForTest()
        test()
        passed++
        println("PASS: $name")
    }
    private fun start(id: Long, route: TaskEvidenceLedger.Route) {
        TaskEvidenceLedger.begin(id)
        TaskEvidenceLedger.route(id, route)
    }
    @JvmStatic fun main(args: Array<String>) {
        checkCase("off-by-default passes local receipt to native ledger without sink") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(sink={ received.add(it) }, sessionId=session, nowMs={ throw AssertionError("disabled clock touched") })
            start(10,TaskEvidenceLedger.Route.LOCAL)
            port.recordLocal(10,torch,confirmed)
            check(received.isEmpty())
            check(TaskEvidenceLedger.get(10)?.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(10)?.actionReceipts?.total==1)
        }
        checkCase("off-by-default passes cloud receipt to native ledger without sink") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(sink={ received.add(it) })
            start(11,TaskEvidenceLedger.Route.CLOUD)
            port.recordCloudAction(11,torch,confirmed)
            check(received.isEmpty())
            check(TaskEvidenceLedger.get(11)?.status==TaskEvidenceLedger.Status.RUNNING)
            check(TaskEvidenceLedger.get(11)?.actionReceipts?.total==1)
        }
        checkCase("enabled local records accepted receipt once") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={true},sink={received.add(it)},sessionId=session,nowMs={now})
            start(12,TaskEvidenceLedger.Route.LOCAL)
            port.recordLocal(12,torch,confirmed)
            port.recordLocal(12,torch,confirmed)
            check(received.size==1)
            check(received[0].taskId==12L && received[0].sessionId==session)
            check(received[0].evidence==EvidenceKind.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(12)?.actionReceipts?.total==1)
        }
        checkCase("enabled cloud retains multi-step task status") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={true},sink={received.add(it)},sessionId=session,nowMs={now})
            start(13,TaskEvidenceLedger.Route.CLOUD)
            port.recordCloudAction(13,torch,confirmed)
            check(received.size==1)
            check(TaskEvidenceLedger.get(13)?.status==TaskEvidenceLedger.Status.RUNNING)
            TaskEvidenceLedger.modelReturned(13)
            check(TaskEvidenceLedger.get(13)?.status==TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
        }
        checkCase("cancelled task remains cancelled and never reaches sink") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={true},sink={received.add(it)},nowMs={now})
            start(14,TaskEvidenceLedger.Route.LOCAL)
            TaskEvidenceLedger.cancelled(14)
            port.recordLocal(14,torch,confirmed)
            check(received.isEmpty())
            check(TaskEvidenceLedger.get(14)?.status==TaskEvidenceLedger.Status.CANCELLED)
            check(TaskEvidenceLedger.get(14)?.actionReceipts?.total==0)
        }
        checkCase("unknown task id does not become an event") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={true},sink={received.add(it)},nowMs={now})
            port.recordLocal(999,torch,confirmed)
            check(received.isEmpty())
            check(TaskEvidenceLedger.get(999)==null)
        }
        checkCase("unsupported action remains counted but not published") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={true},sink={received.add(it)},nowMs={now})
            start(15,TaskEvidenceLedger.Route.LOCAL)
            port.recordLocal(15,Action.Home,Result.success("done"))
            check(received.isEmpty())
            check(TaskEvidenceLedger.get(15)?.actionReceipts?.total==1)
        }
        checkCase("feature-flag failure fails off, keeps original evidence result") {
            val port=LabEvidenceReceiptPort(enabled={throw IllegalStateException("bad prefs")},sink={throw AssertionError("sink touched")})
            start(16,TaskEvidenceLedger.Route.LOCAL)
            port.recordLocal(16,torch,confirmed)
            check(TaskEvidenceLedger.get(16)?.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
        }
        checkCase("clock failure skips memory but still accounts exactly once") {
            val port=LabEvidenceReceiptPort(enabled={true},nowMs={throw IllegalArgumentException("no clock")},sink={throw AssertionError("sink touched")})
            start(17,TaskEvidenceLedger.Route.LOCAL)
            port.recordLocal(17,torch,confirmed)
            check(TaskEvidenceLedger.get(17)?.actionReceipts?.total==1)
        }
        checkCase("sink failure cannot retroactively block an accepted Android result") {
            val port=LabEvidenceReceiptPort(enabled={true},nowMs={now},sink={throw IllegalStateException("storage bad")})
            start(18,TaskEvidenceLedger.Route.LOCAL)
            port.recordLocal(18,torch,confirmed)
            check(TaskEvidenceLedger.get(18)?.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(18)?.actionReceipts?.total==1)
        }
        checkCase("wrong route preserves accounting but never publishes a receipt") {
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={true},nowMs={now},sink={received.add(it)})
            start(19,TaskEvidenceLedger.Route.LOCAL)
            port.recordCloudAction(19,torch,confirmed)
            check(received.isEmpty())
            check(TaskEvidenceLedger.get(19)?.actionReceipts?.total==1)
        }
        checkCase("changing flag between tasks affects only new history writes") {
            var enabled=false
            val received=mutableListOf<VerifiedActionEvent>()
            val port=LabEvidenceReceiptPort(enabled={enabled},nowMs={now},sink={received.add(it)})
            start(20,TaskEvidenceLedger.Route.CLOUD)
            port.recordCloudAction(20,torch,confirmed)
            enabled=true
            start(21,TaskEvidenceLedger.Route.CLOUD)
            port.recordCloudAction(21,torch,confirmed)
            check(received.single().taskId==21L)
            check(TaskEvidenceLedger.get(20)?.actionReceipts?.total==1)
            check(TaskEvidenceLedger.get(21)?.actionReceipts?.total==1)
        }
        checkCase("parallel cancellation cannot publish rejected late results") {
            val received=java.util.Collections.synchronizedList(mutableListOf<VerifiedActionEvent>())
            val port=LabEvidenceReceiptPort(enabled={true},nowMs={now},sink={received.add(it)})
            repeat(100) { i ->
                TaskEvidenceLedger.resetForTest()
                received.clear()
                val id=1000L+i
                start(id,TaskEvidenceLedger.Route.LOCAL)
                val go=CountDownLatch(1)
                val execute=Thread { go.await();port.recordLocal(id,torch,confirmed) }
                val cancel=Thread { go.await();TaskEvidenceLedger.cancelled(id) }
                execute.start(); cancel.start(); go.countDown()
                execute.join(2500);cancel.join(2500)
                check(!execute.isAlive && !cancel.isAlive)
                val snap=TaskEvidenceLedger.get(id)!!
                val events=received.toList()
                if(snap.status==TaskEvidenceLedger.Status.CANCELLED) {
                    check(events.isEmpty() && snap.actionReceipts.total==0)
                } else {
                    check(snap.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
                    check(events.size==1 && snap.actionReceipts.total==1)
                }
            }
        }
        println("CELL-05.3 receipt port: $passed PASS")
    }
}
