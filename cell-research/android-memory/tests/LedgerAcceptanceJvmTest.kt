package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import io.jarvis.mobile.diagnostics.VoiceTaskTrace
import java.util.UUID

/** Read-only CELL-05.1 compatibility/negative tests against exact pinned Jarvis source. */
object LedgerAcceptanceJvmTest {
    @JvmStatic fun main(args: Array<String>) {
        var passed=0
        fun test(name: String, checkCase: () -> Unit) {
            TaskEvidenceLedger.resetForTest()
            checkCase(); passed++
            println("PASS: $name")
        }
        val flashlight=Action.SetFlashlight(true)
        val ok=Result.success("Flashlight on confirmed")
        val session=UUID.randomUUID()

        test("accepted local receipt confirms once and is terminal") {
            TaskEvidenceLedger.begin(10)
            TaskEvidenceLedger.route(10,TaskEvidenceLedger.Route.LOCAL)
            TaskEvidenceLedger.localResult(10,flashlight,ok)
            val first=TaskEvidenceLedger.get(10)!!
            check(first.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
            check(first.evidence==VoiceTaskTrace.Evidence.STATE_CONFIRMED)
            check(first.actionReceipts.total==1)
            TaskEvidenceLedger.localResult(10,flashlight,ok)
            check(TaskEvidenceLedger.get(10)?.actionReceipts?.total==1)
        }
        test("cancelled local task refuses late successful outcome") {
            TaskEvidenceLedger.begin(11)
            TaskEvidenceLedger.route(11,TaskEvidenceLedger.Route.LOCAL)
            TaskEvidenceLedger.cancelled(11)
            TaskEvidenceLedger.localResult(11,flashlight,ok)
            val snapshot=TaskEvidenceLedger.get(11)!!
            check(snapshot.status==TaskEvidenceLedger.Status.CANCELLED)
            check(snapshot.actionReceipts.total==0)
            val UNSAFE_CANDIDATE=JarvisReceiptMapper.fromTypedResult(flashlight,ok,RouteKind.LOCAL,session,11,"unknown",System.currentTimeMillis())
            check(UNSAFE_CANDIDATE?.evidence==EvidenceKind.STATE_CONFIRMED)
            // Negative proof: mapper by itself does not honor cancellation.
            // Do not persist UNSAFE_CANDIDATE unless accepted by trusted ledger.
        }
        test("cloud accepted action is not proof of entire cloud task") {
            TaskEvidenceLedger.begin(12)
            TaskEvidenceLedger.route(12,TaskEvidenceLedger.Route.CLOUD)
            TaskEvidenceLedger.recordActionResult(12,flashlight,ok)
            val snap=TaskEvidenceLedger.get(12)!!
            check(snap.status==TaskEvidenceLedger.Status.RUNNING)
            check(snap.actionReceipts.stateConfirmed==1)
            TaskEvidenceLedger.modelReturned(12)
            check(TaskEvidenceLedger.get(12)?.status==TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
        }
        test("cancelled cloud task ignores late action") {
            TaskEvidenceLedger.begin(13)
            TaskEvidenceLedger.route(13,TaskEvidenceLedger.Route.CLOUD)
            TaskEvidenceLedger.cancelled(13)
            TaskEvidenceLedger.recordActionResult(13,flashlight,ok)
            val snap=TaskEvidenceLedger.get(13)!!
            check(snap.status==TaskEvidenceLedger.Status.CANCELLED)
            check(snap.actionReceipts.total==0)
        }
        test("unknown and absent task IDs cannot be accepted") {
            TaskEvidenceLedger.recordActionResult(0,flashlight,ok)
            TaskEvidenceLedger.localResult(999,flashlight,ok)
            check(TaskEvidenceLedger.get(999)==null)
            check(TaskEvidenceLedger.recent().isEmpty())
        }
        test("failed typed result cannot be upgraded to success") {
            TaskEvidenceLedger.begin(14)
            TaskEvidenceLedger.route(14,TaskEvidenceLedger.Route.LOCAL)
            TaskEvidenceLedger.localResult(14,flashlight,Result.failure(SecurityException("blocked")))
            val snap=TaskEvidenceLedger.get(14)!!
            check(snap.status==TaskEvidenceLedger.Status.BLOCKED)
            check(snap.actionReceipts.blocked==1)
        }
        println("CELL-05.1 exact Jarvis ledger: $passed PASS (includes intentional negative gap)")
    }
}
