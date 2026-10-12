package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.spec.SecretKeySpec

/** Host tests against the real pinned TaskEvidenceLedger, without modifying it. */
object AcceptedBridgeJvmTest {
    private val session = UUID.fromString("00000000-0000-0000-0000-000000000202")
    private val torch = Action.SetFlashlight(true)
    private val success = Result.success("Flashlight on confirmed")
    private const val NOW = 1_792_000_000_000L
    private val key = SecretKeySpec(ByteArray(32){ it.toByte() }, "AES")
    private var tests = 0
    private fun verify(name:String, work:()->Unit){TaskEvidenceLedger.resetForTest();work();tests++;println("PASS: $name")}
    private fun begin(id:Long, route:TaskEvidenceLedger.Route){TaskEvidenceLedger.begin(id);TaskEvidenceLedger.route(id,route)}
    private fun local(id:Long, act:Action=torch, result:Result<String> = success, now:Long=NOW) =
        AcceptedReceiptBridge.recordLocal(act,result,session,id,"unknown",now)
    private fun cloud(id:Long, act:Action=torch, result:Result<String> = success) =
        AcceptedReceiptBridge.recordCloudAction(act,result,session,id,"unknown",NOW)
    private fun bytes():JournalBytes=object:JournalBytes{
        private var blob:ByteArray?=null
        override fun read()=blob?.clone()
        override fun replace(bytes:ByteArray){blob=bytes.clone()}
        override fun erase(){blob=null}
    }
    @JvmStatic fun main(args:Array<String>){
        verify("accepted local receipt produces one event, not a second ledger record"){
            begin(10,TaskEvidenceLedger.Route.LOCAL)
            check(local(10)?.evidence==EvidenceKind.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(10)?.actionReceipts?.total==1)
            check(local(10)==null)
            check(TaskEvidenceLedger.get(10)?.actionReceipts?.total==1)
        }
        verify("cancelled local receipt yields no candidate"){
            begin(11,TaskEvidenceLedger.Route.LOCAL)
            TaskEvidenceLedger.cancelled(11)
            check(local(11)==null)
            check(TaskEvidenceLedger.get(11)?.actionReceipts?.total==0)
        }
        verify("cancelled cloud receipt yields no candidate"){
            begin(12,TaskEvidenceLedger.Route.CLOUD)
            TaskEvidenceLedger.cancelled(12)
            check(cloud(12)==null)
            check(TaskEvidenceLedger.get(12)?.actionReceipts?.total==0)
        }
        verify("cloud steps do not mark entire task successful"){
            begin(13,TaskEvidenceLedger.Route.CLOUD)
            check(cloud(13)?.evidence==EvidenceKind.STATE_CONFIRMED)
            check(TaskEvidenceLedger.get(13)?.status==TaskEvidenceLedger.Status.RUNNING)
            TaskEvidenceLedger.modelReturned(13)
            check(TaskEvidenceLedger.get(13)?.status==TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
        }
        verify("wrong route and absent tasks are rejected"){
            begin(14,TaskEvidenceLedger.Route.LOCAL)
            check(cloud(14)==null)
            check(TaskEvidenceLedger.get(14)?.actionReceipts?.total==1) // preserve native ledger accounting
            check(local(444)==null)
        }
        verify("accepted unverified receipt stays unverified"){
            begin(15,TaskEvidenceLedger.Route.LOCAL)
            check(local(15,result=Result.success("accepted"))?.evidence==EvidenceKind.RETURNED_UNVERIFIED)
            check(TaskEvidenceLedger.get(15)?.status==TaskEvidenceLedger.Status.RETURNED_UNVERIFIED)
        }
        verify("excluded action still reaches ledger without becoming persisted experience"){
            begin(16,TaskEvidenceLedger.Route.LOCAL)
            check(local(16,Action.Home,Result.success("ok"))==null)
            check(TaskEvidenceLedger.get(16)?.actionReceipts?.total==1)
        }
        verify("unclassified route still records real result, never emits memory"){
            TaskEvidenceLedger.begin(43) // route UNKNOWN
            check(local(43)==null)
            check(TaskEvidenceLedger.get(43)?.actionReceipts?.total==1)
        }
        verify("concurrent cancel and accept are serialized by the actual ledger monitor"){
            repeat(80){i->
                TaskEvidenceLedger.resetForTest()
                val id=100L+i
                begin(id,TaskEvidenceLedger.Route.LOCAL)
                val start=CountDownLatch(1)
                var emitted:VerifiedActionEvent?=null
                val a=Thread {start.await();emitted=local(id)}
                val b=Thread {start.await();TaskEvidenceLedger.cancelled(id)}
                a.start();b.start();start.countDown()
                a.join(2000);b.join(2000)
                check(!a.isAlive && !b.isAlive)
                val outcome=TaskEvidenceLedger.get(id)!!
                if(emitted==null){
                    check(outcome.status==TaskEvidenceLedger.Status.CANCELLED)
                    check(outcome.actionReceipts.total==0)
                } else {
                    check(outcome.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
                    check(outcome.actionReceipts.total==1)
                }
            }
        }
        verify("invalid event metadata cannot break accepted action"){
            begin(17,TaskEvidenceLedger.Route.LOCAL)
            check(local(17,now=0L)==null)
            check(TaskEvidenceLedger.get(17)?.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
        }
        verify("disable queue implies zero journal reads and no queued events"){
            val reads=AtomicInteger(0)
            val backend=object:JournalBytes{
                override fun read():ByteArray?{reads.incrementAndGet();return null}
                override fun replace(bytes:ByteArray){reads.incrementAndGet()}
                override fun erase(){}
            }
            val writer=BoundedExperienceWriter(SafeExperienceObserver(ExperienceJournal(backend,key,{false},{NOW})))
            begin(18,TaskEvidenceLedger.Route.LOCAL)
            check(!writer.offer(requireNotNull(local(18))))
            writer.close()
            check(writer.awaitTerminationForTest(2000))
            check(reads.get()==0)
        }
        verify("async writer persists after accepted ledger receipt and graceful close"){
            val journal=ExperienceJournal(bytes(),key,{true},{NOW})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),enabled={true})
            begin(19,TaskEvidenceLedger.Route.LOCAL)
            check(writer.offer(requireNotNull(local(19))))
            writer.close()
            check(writer.awaitTerminationForTest(3000))
            check(journal.historicalSnapshot().single().taskId==19L)
            check(writer.counters().saved==1)
        }
        verify("queue saturates without blocking caller and counts rejected events"){
            val entered=CountDownLatch(1)
            val release=CountDownLatch(1)
            val backend=object:JournalBytes {
                private var buf:ByteArray?=null
                override fun read():ByteArray?{entered.countDown();check(release.await(3,TimeUnit.SECONDS));return buf}
                override fun replace(bytes:ByteArray){buf=bytes.clone()}
                override fun erase(){buf=null}
            }
            val journal=ExperienceJournal(backend,key,{true},{NOW})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),enabled={true},queueCapacity=1)
            try {
                begin(20,TaskEvidenceLedger.Route.CLOUD)
                val e1=requireNotNull(cloud(20))
                val e2= e1.copy(eventId=UUID.randomUUID())
                val e3= e1.copy(eventId=UUID.randomUUID())
                check(writer.offer(e1))
                check(entered.await(3,TimeUnit.SECONDS))
                check(writer.offer(e2))
                val start=System.nanoTime()
                check(!writer.offer(e3))
                check(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<300)
                check(writer.counters().dropped>=1)
            } finally {release.countDown();writer.close()}
            check(writer.awaitTerminationForTest(3000))
        }
        verify("queue isolates storage exceptions and preserves ledger state"){
            val bad=object:JournalBytes{
                override fun read():ByteArray?=throw IllegalStateException("test IO")
                override fun replace(bytes:ByteArray):Unit=throw IllegalStateException("test IO")
                override fun erase(){}
            }
            val writer=BoundedExperienceWriter(SafeExperienceObserver(ExperienceJournal(bad,key,{true},{NOW})),{true})
            begin(21,TaskEvidenceLedger.Route.LOCAL)
            check(writer.offer(requireNotNull(local(21))))
            writer.close();check(writer.awaitTerminationForTest(3000))
            check(writer.counters().dropped==1)
            check(TaskEvidenceLedger.get(21)?.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
        }
        verify("feature disabled while queued prevents later event write"){
            val entered=CountDownLatch(1)
            val release=CountDownLatch(1)
            var allow=true
            val backend=object:JournalBytes{
                private var blob:ByteArray?=null
                override fun read():ByteArray?{
                    if (blob==null) {entered.countDown();check(release.await(3,TimeUnit.SECONDS))}
                    return blob?.clone()
                }
                override fun replace(bytes:ByteArray){blob=bytes.clone()}
                override fun erase(){blob=null}
            }
            val journal=ExperienceJournal(backend,key,{true},{NOW})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),{allow},queueCapacity=2)
            try{
                begin(81,TaskEvidenceLedger.Route.CLOUD)
                val first=requireNotNull(cloud(81))
                check(writer.offer(first))
                check(entered.await(3,TimeUnit.SECONDS))
                check(writer.offer(first.copy(eventId=UUID.randomUUID())))
                allow=false
            } finally {release.countDown();writer.close()}
            check(writer.awaitTerminationForTest(3000))
            check(journal.historicalSnapshot().size==1)
            check(writer.counters().dropped==1)
        }
        verify("broken feature flag and closed queue fail without affecting Android ledger"){
            val writer=BoundedExperienceWriter(
                SafeExperienceObserver(ExperienceJournal(bytes(),key,{true},{NOW})),
                enabled={throw IllegalArgumentException("bad settings")})
            begin(82,TaskEvidenceLedger.Route.LOCAL)
            check(!writer.offer(requireNotNull(local(82))))
            writer.close();check(writer.awaitTerminationForTest(3000))
            check(TaskEvidenceLedger.get(82)?.status==TaskEvidenceLedger.Status.STATE_CONFIRMED)
        }
        println("CELL-05.2 bridge/queue: $tests PASS")
    }
}
