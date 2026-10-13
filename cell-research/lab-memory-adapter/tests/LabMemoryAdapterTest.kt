package io.jarvis.mobile.cellresearch.adapter

import io.jarvis.mobile.cellresearch.*
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.spec.SecretKeySpec

/** Host JVM tests of adapter contracts, never an AndroidKeyStore substitute. */
object LabMemoryAdapterTest {
    private var passed = 0
    private class Bytes : JournalBytes {
        var blob: ByteArray? = null
        var reads = 0
        override fun read(): ByteArray? { reads++; return blob?.clone() }
        override fun replace(bytes: ByteArray) { blob = bytes.clone() }
        override fun erase() { blob = null }
    }
    private fun event(evidence: EvidenceKind = EvidenceKind.STATE_CONFIRMED) = VerifiedActionEvent(
        UUID.randomUUID(), UUID.randomUUID(), 1, System.currentTimeMillis(),
        RouteKind.LOCAL, ActionKind.SET_FLASHLIGHT, evidence, "unknown")
    private fun journal(bytes: JournalBytes, enabled: () -> Boolean = { true }) = ExperienceJournal(
        bytes, SecretKeySpec(ByteArray(32) { it.toByte() }, "AES"), enabled)
    private fun <T> java.util.concurrent.CompletableFuture<T>.result(): T = get(5, TimeUnit.SECONDS)
    private fun case(name: String, test: () -> Unit) { test(); passed++; println("PASS: $name") }

    @JvmStatic fun main(args: Array<String>) {
        case("confirmed typed event roundtrip and historical status") {
            val bytes = Bytes(); val event = event()
            LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { journal(bytes) }).use { adapter ->
                check(adapter.writeVerified(event).result().value == LabMemoryAdapter.WriteStatus.STORED)
                check(adapter.readVerified().result().value == listOf(event))
                check(adapter.confirmationStatus(event.eventId).result().value ==
                    LabMemoryAdapter.Confirmation.CONFIRMED_HISTORICAL)
                check(adapter.confirmationStatus(UUID.randomUUID()).result().value == LabMemoryAdapter.Confirmation.UNKNOWN)
            }
        }
        case("unverified failed blocked cancelled events never persist") {
            val bytes = Bytes()
            val opens = AtomicInteger()
            LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { opens.incrementAndGet(); journal(bytes) }).use { adapter ->
                for (kind in EvidenceKind.values().filter { it != EvidenceKind.STATE_CONFIRMED }) {
                    check(adapter.writeVerified(event(kind)).result().value == LabMemoryAdapter.WriteStatus.REJECTED_UNCONFIRMED)
                }
                check(opens.get() == 0) // Reject before possible Keystore initialization.
                check(bytes.blob == null && adapter.readVerified().result().value.isEmpty())
            }
        }
        case("default OFF never opens journal or creates a worker") {
            LabMemoryAdapter("io.jarvis.mobile.lab", journalFactory = { error("factory touched") }).use { adapter ->
                check(adapter.writeVerified(event()).result().availability == LabMemoryAdapter.Availability.OFF)
                check(adapter.readVerified().result().value.isEmpty())
                check(adapter.confirmationStatus(UUID.randomUUID()).result().value == LabMemoryAdapter.Confirmation.UNKNOWN)
            }
        }
        case("non Lab rejects ON without flag or factory access") {
            LabMemoryAdapter("io.jarvis.mobile", { error("flag touched") }, { error("factory touched") }).use { adapter ->
                check(adapter.readVerified().result().availability == LabMemoryAdapter.Availability.NON_LAB)
            }
        }
        case("factory failure and missing backend are neutral not command errors") {
            for (factory in listOf<() -> ExperienceJournal?>({ null }, { throw IllegalStateException() })) {
                LabMemoryAdapter("io.jarvis.mobile.lab", { true }, factory).use { adapter ->
                    check(adapter.writeVerified(event()).result() == LabMemoryAdapter.Reply(
                        LabMemoryAdapter.Availability.UNAVAILABLE, LabMemoryAdapter.WriteStatus.NOT_STORED))
                    check(adapter.readVerified().result().value.isEmpty())
                    check(adapter.confirmationStatus(UUID.randomUUID()).result().value == LabMemoryAdapter.Confirmation.UNKNOWN)
                }
            }
        }
        case("storage exception is isolated from all operations") {
            val broken = object : JournalBytes {
                override fun read(): ByteArray? = throw IllegalStateException()
                override fun replace(bytes: ByteArray) { error("unexpected write") }
                override fun erase() { error("unexpected erase") }
            }
            LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { journal(broken) }).use { adapter ->
                check(adapter.writeVerified(event()).result().availability == LabMemoryAdapter.Availability.UNAVAILABLE)
                check(adapter.readVerified().result().value.isEmpty())
                check(adapter.confirmationStatus(UUID.randomUUID()).result().value == LabMemoryAdapter.Confirmation.UNKNOWN)
            }
        }
        case("bad feature flag fails OFF") {
            LabMemoryAdapter("io.jarvis.mobile.lab", { throw IllegalStateException() }, { error("opened") }).use {
                check(it.readVerified().result().availability == LabMemoryAdapter.Availability.OFF)
            }
        }
        case("closed adapter returns CLOSED without storage") {
            val adapter = LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { error("opened") })
            adapter.close()
            check(adapter.readVerified().result().availability == LabMemoryAdapter.Availability.CLOSED)
        }
        case("bounded queue nonblocking and OFF rechecked before queued IO") {
            val started = CountDownLatch(1); val resume = CountDownLatch(1)
            val enabled = AtomicBoolean(true); val reads = AtomicInteger()
            val bytes = object : JournalBytes {
                override fun read(): ByteArray? {
                    reads.incrementAndGet(); started.countDown()
                    check(resume.await(5, TimeUnit.SECONDS)); return null
                }
                override fun replace(bytes: ByteArray) {}
                override fun erase() {}
            }
            val adapter = LabMemoryAdapter("io.jarvis.mobile.lab", enabled::get, { journal(bytes, enabled::get) }, 1)
            try {
                val first = adapter.readVerified(); check(started.await(5, TimeUnit.SECONDS))
                val queued = adapter.readVerified()
                check(adapter.readVerified().result().availability == LabMemoryAdapter.Availability.BUSY)
                enabled.set(false); resume.countDown()
                first.result()
                check(queued.result().availability == LabMemoryAdapter.Availability.OFF)
                check(reads.get() == 1)
            } finally { resume.countDown(); adapter.close() }
        }
        case("factory and IO run on worker; single journal reused; read bounded") {
            val caller = Thread.currentThread(); val calls = AtomicInteger()
            LabMemoryAdapter("io.jarvis.mobile.lab", { true }, {
                check(Thread.currentThread() != caller); calls.incrementAndGet(); journal(Bytes())
            }).use {
                check(it.readVerified(0).result().value.isEmpty())
                check(it.readVerified(Int.MAX_VALUE).result().value.isEmpty())
                check(calls.get() == 1)
            }
        }
        case("duplicate does not claim a new stored receipt") {
            val item = event()
            LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { journal(Bytes()) }).use {
                check(it.writeVerified(item).result().value == LabMemoryAdapter.WriteStatus.STORED)
                check(it.writeVerified(item).result().value == LabMemoryAdapter.WriteStatus.NOT_STORED)
                check(it.readVerified().result().value == listOf(item))
            }
        }
        case("existing unverified history is not returned as confirmed") {
            val storage = journal(Bytes())
            val bad = event(EvidenceKind.RETURNED_UNVERIFIED); check(storage.append(bad))
            LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { storage }).use {
                check(it.readVerified().result().value.isEmpty())
                check(it.confirmationStatus(bad.eventId).result().value == LabMemoryAdapter.Confirmation.UNKNOWN)
            }
        }
        case("close resolves queued futures CLOSED without blocking caller") {
            val entered = CountDownLatch(1); val resume = CountDownLatch(1)
            val bytes = object : JournalBytes {
                override fun read(): ByteArray? {
                    entered.countDown(); check(resume.await(5, TimeUnit.SECONDS)); return null
                }
                override fun replace(bytes: ByteArray) {}
                override fun erase() {}
            }
            val adapter = LabMemoryAdapter("io.jarvis.mobile.lab", { true }, { journal(bytes) }, 1)
            try {
                val active = adapter.readVerified(); check(entered.await(5, TimeUnit.SECONDS))
                val queued = adapter.readVerified()
                adapter.close() // Must return while the storage read is still blocked.
                check(!active.isDone)
                resume.countDown(); active.result()
                check(queued.result().availability == LabMemoryAdapter.Availability.CLOSED)
            } finally { resume.countDown(); adapter.close() }
        }
        println("Lab Memory Adapter JVM: $passed PASS; Android runtime NOT RUN")
    }
}
