package io.jarvis.mobile.cellresearch

import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.spec.SecretKeySpec

/** Regression: queued / in-flight pre-erase receipts must never repopulate erased history. */
object EraseQueueBarrierJvmTest {
    private val now = System.currentTimeMillis()
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private fun event(id: Long) = VerifiedActionEvent(
        UUID(0,id), UUID(0,5009), id, now, RouteKind.LOCAL,
        ActionKind.SET_VOLUME, EvidenceKind.STATE_CONFIRMED, "unknown")
    private class Store : JournalBytes {
        @Volatile var blob: ByteArray? = null
        @Volatile var failErase = false
        override fun read(): ByteArray? = blob?.clone()
        override fun replace(bytes: ByteArray) { blob=bytes.clone() }
        override fun erase() { if (failErase) error("storage unavailable"); blob=null }
    }
    private class Gate {
        val blocked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val hold = AtomicBoolean(false)
        val on = AtomicBoolean(true)
        fun enabled(): Boolean {
            if (Thread.currentThread().name == "cell-experience-writer" && hold.get()) {
                blocked.countDown()
                check(release.await(5, TimeUnit.SECONDS)) { "worker was not released" }
            }
            return on.get()
        }
    }
    private fun await(predicate: () -> Boolean) {
        val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3)
        while (!predicate() && System.nanoTime()<deadline) Thread.sleep(5)
        check(predicate()) { "timed out waiting for async worker" }
    }
    private var passed = 0
    private fun checkCase(name: String, block: () -> Unit) {
        block(); passed++; println("PASS: $name")
    }

    @JvmStatic fun main(args: Array<String>) {
        if (args.contains("legacy")) {
            val store=Store(); val gate=Gate()
            val journal=ExperienceJournal(store,key,{true},{now})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),gate::enabled)
            try {
                check(writer.offer(event(1))); await { writer.counters().saved==1 }
                gate.hold.set(true)
                check(writer.offer(event(2)))
                check(gate.blocked.await(2,TimeUnit.SECONDS))
                journal.eraseByUserRequest() // This is the unsafe pre-CELL-05.9 API
                gate.release.countDown()
                writer.close(); check(writer.awaitTerminationForTest(3000))
                check(journal.historicalSnapshot().isEmpty()) { "PRE_ERASE_EVENT_RESURRECTED" }
            } finally { gate.release.countDown(); writer.close() }
            return
        }
        checkCase("in-flight pre-erase event is removed after async delete completes") {
            val store=Store(); val gate=Gate()
            val journal=ExperienceJournal(store,key,{true},{now})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),gate::enabled,queueCapacity=1)
            try {
                check(writer.offer(event(1))); await { writer.counters().saved==1 }
                gate.hold.set(true)
                check(writer.offer(event(2)))
                check(gate.blocked.await(2,TimeUnit.SECONDS))
                check(writer.offer(event(3))) // fills queue
                val start=System.nanoTime()
                val deleted=writer.eraseHistoryAsync() // drop queued event, enqueue barrier
                check(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<250)
                check(!deleted.isDone) // current writer still in flight
                gate.release.countDown()
                check(deleted.get(4,TimeUnit.SECONDS))
                writer.close(); check(writer.awaitTerminationForTest(3000))
                check(journal.historicalSnapshot().isEmpty())
                val counters=writer.counters()
                check(counters.offered==3 && counters.dropped>=1)
                check(counters.saved+counters.dropped==counters.offered)
            } finally { gate.release.countDown(); writer.close() }
        }
        checkCase("newly submitted post-erase event may persist after the barrier") {
            val gate=Gate(); val store=Store()
            val journal=ExperienceJournal(store,key,{true},{now})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),gate::enabled,queueCapacity=3)
            try {
                gate.hold.set(true)
                check(writer.offer(event(4)))
                check(gate.blocked.await(2,TimeUnit.SECONDS))
                val cleared=writer.eraseHistoryAsync()
                gate.hold.set(false)
                check(writer.offer(event(5))) // strictly after deletion request, queued after barrier
                gate.release.countDown()
                check(cleared.get(4,TimeUnit.SECONDS))
                writer.close(); check(writer.awaitTerminationForTest(3000))
                check(journal.historicalSnapshot().map{it.eventId}==listOf(event(5).eventId))
            } finally { gate.release.countDown(); writer.close() }
        }
        checkCase("repeated delete requests never discard each other's completion") {
            val store=Store(); val gate=Gate()
            val journal=ExperienceJournal(store,key,{true},{now})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),gate::enabled,queueCapacity=3)
            try {
                gate.hold.set(true)
                check(writer.offer(event(6)))
                check(gate.blocked.await(2,TimeUnit.SECONDS))
                val first=writer.eraseHistoryAsync()
                val second=writer.eraseHistoryAsync()
                check(!first.isDone && !second.isDone)
                gate.release.countDown()
                check(first.get(4,TimeUnit.SECONDS) && second.get(4,TimeUnit.SECONDS))
                writer.close(); check(writer.awaitTerminationForTest(3000))
                check(journal.historicalSnapshot().isEmpty())
            } finally { gate.release.countDown(); writer.close() }
        }
        checkCase("explicit delete remains possible when event logging is OFF") {
            val store=Store(); val journal=ExperienceJournal(store,key,{true},{now})
            check(journal.append(event(7)))
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),enabled={false})
            check(writer.eraseHistoryAsync().get(3,TimeUnit.SECONDS))
            writer.close(); check(writer.awaitTerminationForTest(3000))
            check(journal.historicalSnapshot().isEmpty())
        }
        checkCase("storage erase error returns false rather than claiming success") {
            val store=Store(); val journal=ExperienceJournal(store,key,{true},{now})
            check(journal.append(event(8))); store.failErase=true
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),enabled={true})
            check(!writer.eraseHistoryAsync().get(3,TimeUnit.SECONDS))
            writer.close(); check(writer.awaitTerminationForTest(3000))
            store.failErase=false
            check(journal.historicalSnapshot().size==1)
        }
        checkCase("saturated queue drops multiple pre-erase receipts, not delete barriers") {
            val store=Store(); val gate=Gate()
            val journal=ExperienceJournal(store,key,{true},{now})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),gate::enabled,queueCapacity=3)
            try {
                gate.hold.set(true)
                check(writer.offer(event(30)))
                check(gate.blocked.await(2,TimeUnit.SECONDS))
                (31L..33L).forEach { check(writer.offer(event(it))) }
                val done=writer.eraseHistoryAsync()
                gate.release.countDown()
                check(done.get(4,TimeUnit.SECONDS))
                writer.close(); check(writer.awaitTerminationForTest(3000))
                check(journal.historicalSnapshot().isEmpty())
                val counters=writer.counters()
                check(counters.offered==4 && counters.dropped==3 && counters.saved==1)
            } finally { gate.release.countDown(); writer.close() }
        }
        checkCase("ON -> queued -> OFF/erase -> ON never restores old receipts") {
            val store=Store(); val gate=Gate()
            val journal=ExperienceJournal(store,key,{gate.on.get()},{now})
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),gate::enabled,queueCapacity=2)
            try {
                check(writer.offer(event(40))); await { writer.counters().saved==1 }
                gate.hold.set(true)
                check(writer.offer(event(41)))
                check(gate.blocked.await(2,TimeUnit.SECONDS))
                check(writer.offer(event(42)))
                gate.on.set(false) // OFF after enqueue, before explicit deletion
                val completed=writer.eraseHistoryAsync()
                gate.on.set(true) // user re-enabled before prior write resumes
                gate.hold.set(false)
                gate.release.countDown()
                check(completed.get(4,TimeUnit.SECONDS))
                check(writer.offer(event(43)))
                writer.close(); check(writer.awaitTerminationForTest(3000))
                check(journal.historicalSnapshot().map{it.eventId}==listOf(event(43).eventId))
            } finally { gate.release.countDown(); writer.close() }
        }
        checkCase("closed writer rejects deletion and never silently reports success") {
            val store=Store(); val journal=ExperienceJournal(store,key,{true},{now})
            check(journal.append(event(9)))
            val writer=BoundedExperienceWriter(SafeExperienceObserver(journal),enabled={true})
            writer.close(); check(writer.awaitTerminationForTest(3000))
            check(!writer.eraseHistoryAsync().get(2,TimeUnit.SECONDS))
            check(journal.historicalSnapshot().size==1)
        }
        println("CELL-05.9 queue/erase: $passed PASS")
    }
}
