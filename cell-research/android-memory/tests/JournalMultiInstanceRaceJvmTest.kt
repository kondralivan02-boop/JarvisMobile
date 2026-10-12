package io.jarvis.mobile.cellresearch

import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec

/** Deterministic dual-writer test: initial reads try to overlap. */
object JournalMultiInstanceRaceJvmTest {
    private class RacingStorage : JournalBytes {
        @Volatile private var data: ByteArray? = null
        private val reads = CountDownLatch(2)
        override fun read(): ByteArray? {
            val observed = data?.copyOf()
            reads.countDown()
            // On the unsafe implementation, both writers read a null snapshot.
            // With global serialization this times out, then 2nd reads new bytes.
            reads.await(600, TimeUnit.MILLISECONDS)
            return observed
        }
        override fun replace(bytes: ByteArray) { data = bytes.copyOf() }
        override fun erase() { data = null }
    }
    private class EraseRacingStorage : JournalBytes {
        @Volatile private var data: ByteArray? = null
        @Volatile var pauseNextRead = false
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val erased = CountDownLatch(1)
        override fun read(): ByteArray? {
            val observed = data?.copyOf()
            if (pauseNextRead) {
                pauseNextRead = false
                reading.countDown()
                check(release.await(4000, TimeUnit.MILLISECONDS)) { "read never released" }
            }
            return observed
        }
        override fun replace(bytes: ByteArray) { data = bytes.copyOf() }
        override fun erase() { data = null; erased.countDown() }
    }
    private fun checkEraseCannotResurrectOldRecords() {
        val now = System.currentTimeMillis()
        val key = SecretKeySpec(ByteArray(32) {it.toByte()}, "AES")
        val storage = EraseRacingStorage()
        val writer = ExperienceJournal(storage, key, { true }, { now })
        val eraser = ExperienceJournal(storage, key, { true }, { now })
        val old = VerifiedActionEvent(UUID(0, 81), UUID(0, 25), 81, now,
            RouteKind.LOCAL, ActionKind.SET_VOLUME, EvidenceKind.STATE_CONFIRMED, "unknown")
        check(writer.append(old))
        storage.pauseNextRead = true
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        val a = Thread { try { check(writer.append(old.copy(eventId = UUID(0, 82)))) }
            catch (t: Throwable) { errors.add(t) } }
        a.start()
        check(storage.reading.await(2500, TimeUnit.MILLISECONDS)) { "writer failed to enter read" }
        val b = Thread { try { eraser.eraseByUserRequest() }
            catch (t: Throwable) { errors.add(t) } }
        b.start()
        // Unsafe code can delete during the writer's stale read; safe code
        // blocks erase until the append transaction finishes.
        storage.erased.await(400, TimeUnit.MILLISECONDS)
        storage.release.countDown()
        a.join(5000); b.join(5000)
        check(!a.isAlive && !b.isAlive && errors.isEmpty()) { "race failed: $errors" }
        check(writer.historicalSnapshot().isEmpty()) { "RESURRECTED_AFTER_ERASE" }
        println("PASS: explicit erase cannot resurrect old records during append")
    }
    @JvmStatic fun main(args: Array<String>) {
        if (args.contains("erase-only")) {
            checkEraseCannotResurrectOldRecords()
            return
        }
        val now = System.currentTimeMillis()
        val key = SecretKeySpec(ByteArray(32) {it.toByte()}, "AES")
        val shared = RacingStorage()
        val first = ExperienceJournal(shared, key, { true }, { now })
        val second = ExperienceJournal(shared, key, { true }, { now })
        val event1 = VerifiedActionEvent(UUID(0, 1), UUID(0, 20), 1, now,
            RouteKind.LOCAL, ActionKind.SET_FLASHLIGHT, EvidenceKind.STATE_CONFIRMED, "unknown")
        val event2 = event1.copy(eventId = UUID(0,2), taskId = 2)
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        fun thread(target: ExperienceJournal, event: VerifiedActionEvent) = Thread {
            try { check(target.append(event)) } catch(t: Throwable) { errors.add(t) }
        }
        val a = thread(first, event1)
        val b = thread(second, event2)
        a.start(); b.start(); a.join(5000); b.join(5000)
        check(!a.isAlive && !b.isAlive) { "writer deadlock" }
        check(errors.isEmpty()) { "writer exception: $errors" }
        val result = first.historicalSnapshot().map { it.eventId }.toSet()
        check(result == setOf(event1.eventId, event2.eventId)) {
            "LOST_UPDATE: expected 2 accepted events, persisted only " + result.size
        }
        println("PASS: two independent journal instances preserve both accepted events")
        checkEraseCannotResurrectOldRecords()
    }
}
