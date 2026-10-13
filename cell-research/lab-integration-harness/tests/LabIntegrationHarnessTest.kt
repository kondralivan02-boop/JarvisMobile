package io.jarvis.mobile.cellresearch.integration

import io.jarvis.mobile.cellresearch.*
import io.jarvis.mobile.cellresearch.adapter.LabMemoryAdapter
import io.jarvis.mobile.cellresearch.contract.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.spec.SecretKeySpec

/** JVM integration of REAL contract/adapter/journal; only Jarvis and key/provider are host fixtures. */
object LabIntegrationHarnessTest {
    private var passed = 0
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES") // Public host fixture, not AndroidKeyStore.
    private fun event(kind: ActionKind = ActionKind.SET_FLASHLIGHT,
                      evidence: EvidenceKind = EvidenceKind.STATE_CONFIRMED) = VerifiedActionEvent(
        UUID.randomUUID(), UUID.randomUUID(), 1, System.currentTimeMillis(),
        RouteKind.LOCAL, kind, evidence, "unknown")
    private fun <T> CompletableFuture<T>.result(): T = get(5, TimeUnit.SECONDS)
    private fun test(name: String, body: () -> Unit) { body(); passed++; println("PASS: $name") }

    private class Fixture(
        val root: Path,
        val on: AtomicBoolean = AtomicBoolean(true),
        packageName: String = "io.jarvis.mobile.lab"
    ) : AutoCloseable {
        val path = root.resolve("history.cel")
        val opens = AtomicInteger()
        val accesses = AtomicInteger()
        val corrupt = AtomicBoolean(false)
        val pauseRead = AtomicBoolean(false)
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val storage = object : JournalBytes {
            private val disk = AtomicPrivateFileJournal(path)
            override fun read(): ByteArray? {
                accesses.incrementAndGet()
                if (corrupt.get()) throw IOException("injected storage failure")
                if (pauseRead.compareAndSet(true, false)) {
                    entered.countDown(); check(resume.await(5, TimeUnit.SECONDS))
                }
                return disk.read()
            }
            override fun replace(bytes: ByteArray) { accesses.incrementAndGet(); disk.replace(bytes) }
            override fun erase() { accesses.incrementAndGet(); disk.erase() }
        }
        val adapter = LabMemoryAdapter(packageName, on::get, {
            opens.incrementAndGet(); ExperienceJournal(storage, key, on::get)
        })
        val contract: MemoryContract = AdapterMemoryContract(adapter)
        // Keep mock inspection ON even in OFF test: exercise the adapter's actual OFF guard.
        val jarvis = MockJarvis({ true }, { contract })
        override fun close() { resume.countDown(); adapter.close() }
    }

    @JvmStatic fun main(args: Array<String>) {
        val root = Files.createTempDirectory("cell063-integration-")
        try {
            fun fixture(name: String, enabled: Boolean = true, packageName: String = "io.jarvis.mobile.lab"): Fixture {
                val dir = Files.createDirectory(root.resolve(name))
                return Fixture(dir, AtomicBoolean(enabled), packageName)
            }
            test("verified write -> actual encrypted storage -> contract query -> historical confirmation") {
                fixture("verified").use { f ->
                    val receipt = event()
                    // Separate trusted test producer; the mock's read contract has NO write API.
                    check(f.adapter.writeVerified(receipt).result().value == LabMemoryAdapter.WriteStatus.STORED)
                    check(Files.isRegularFile(f.path) && Files.size(f.path) > 0)
                    check(f.jarvis.previewHistory().result().entries == listOf(
                        HistoricalEntry(receipt.eventId, receipt.createdAtMs, HistoricalKind.FLASHLIGHT,
                            Confirmation.CONFIRMED_HISTORICAL)))
                    check(f.jarvis.historicalStatus(receipt.eventId).result().confirmation == Confirmation.CONFIRMED_HISTORICAL)
                    // Reopen actual disk journal: result did not come from a fabricated mock answer.
                    check(ExperienceJournal(AtomicPrivateFileJournal(f.path), key, { true })
                        .historicalSnapshot() == listOf(receipt))
                    check(f.jarvis.actionLog().isEmpty())
                }
            }
            test("empty storage -> UNKNOWN; no journal file created") {
                fixture("empty").use { f ->
                    check(f.jarvis.previewHistory().result().entries.isEmpty())
                    val status = f.jarvis.historicalStatus(UUID.randomUUID()).result()
                    check(status.availability == MemoryAvailability.AVAILABLE && status.confirmation == Confirmation.UNKNOWN)
                    check(!Files.exists(f.path))
                }
            }
            test("adapter OFF -> zero factory and storage calls; mock retains command behavior") {
                fixture("off", false).use { f ->
                    check(f.adapter.writeVerified(event()).result().availability == LabMemoryAdapter.Availability.OFF)
                    check(f.jarvis.previewHistory().result().availability == MemoryAvailability.OFF)
                    check(f.jarvis.historicalStatus(UUID.randomUUID()).result().confirmation == Confirmation.UNKNOWN)
                    check(f.opens.get() == 0 && f.accesses.get() == 0 && !Files.exists(f.path))
                    val baseline = MockJarvis()
                    for ((authorized, consent) in listOf(false to true, true to false, true to true))
                        check(f.jarvis.execute(MockJarvis.Command.FLASHLIGHT, authorized, consent) ==
                            baseline.execute(MockJarvis.Command.FLASHLIGHT, authorized, consent))
                    check(f.jarvis.actionLog() == baseline.actionLog())
                }
            }
            test("storage IO failure -> neutral history/UNKNOWN; agent keeps running") {
                fixture("failure").use { f ->
                    f.corrupt.set(true)
                    check(f.adapter.writeVerified(event()).result().availability == LabMemoryAdapter.Availability.UNAVAILABLE)
                    check(f.jarvis.previewHistory().result().entries.isEmpty())
                    check(f.jarvis.historicalStatus(UUID.randomUUID()).result().confirmation == Confirmation.UNKNOWN)
                    check(f.jarvis.execute(MockJarvis.Command.GREETING, false, false) == MockJarvis.Outcome.REPLY_READY)
                    check(f.jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, true) == MockJarvis.Outcome.SIMULATED_DISPATCH)
                    check(f.jarvis.actionLog().size == 1)
                }
            }
            test("historical record grants neither authorization nor user consent or dispatch") {
                fixture("authority").use { f ->
                    val receipt = event(ActionKind.SET_VOLUME)
                    f.adapter.writeVerified(receipt).result()
                    check(f.jarvis.historicalStatus(receipt.eventId).result().confirmation == Confirmation.CONFIRMED_HISTORICAL)
                    check(f.jarvis.previewHistory().result().entries.single().kind == HistoricalKind.VOLUME)
                    check(f.jarvis.actionLog().isEmpty())
                    check(f.jarvis.execute(MockJarvis.Command.FLASHLIGHT, false, true) == MockJarvis.Outcome.BLOCKED)
                    check(f.jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, false) == MockJarvis.Outcome.BLOCKED)
                    check(f.jarvis.actionLog().isEmpty())
                }
            }
            test("actual damaged ciphertext -> UNKNOWN without overwriting stored bytes") {
                fixture("ciphertext").use { f ->
                    val receipt = event(); f.adapter.writeVerified(receipt).result()
                    val bytes = Files.readAllBytes(f.path)
                    bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
                    Files.write(f.path, bytes)
                    val status = f.jarvis.historicalStatus(receipt.eventId).result()
                    check(status.availability == MemoryAvailability.UNAVAILABLE && status.confirmation == Confirmation.UNKNOWN)
                    check(f.jarvis.previewHistory().result().entries.isEmpty())
                    check(Files.readAllBytes(f.path).contentEquals(bytes))
                    check(f.jarvis.execute(MockJarvis.Command.GREETING, false, false) == MockJarvis.Outcome.REPLY_READY)
                }
            }
            test("unconfirmed producer event cannot cross storage/contract boundary") {
                fixture("unconfirmed").use { f ->
                    val receipt = event(evidence = EvidenceKind.RETURNED_UNVERIFIED)
                    check(f.adapter.writeVerified(receipt).result().value == LabMemoryAdapter.WriteStatus.REJECTED_UNCONFIRMED)
                    check(f.opens.get() == 0 && f.accesses.get() == 0)
                    check(f.jarvis.historicalStatus(receipt.eventId).result().confirmation == Confirmation.UNKNOWN)
                    check(!Files.exists(f.path))
                }
            }
            test("non Lab storage is inaccessible across bridge") {
                fixture("nonlab", packageName = "io.jarvis.mobile").use { f ->
                    check(f.jarvis.previewHistory().result().availability == MemoryAvailability.UNAVAILABLE)
                    check(f.jarvis.historicalStatus(UUID.randomUUID()).result().confirmation == Confirmation.UNKNOWN)
                    check(f.opens.get() == 0 && f.accesses.get() == 0)
                }
            }
            test("late actual storage query after STOP cannot initiate a command") {
                fixture("stop").use { f ->
                    val receipt = event(); f.adapter.writeVerified(receipt).result()
                    f.pauseRead.set(true)
                    val pending = f.jarvis.historicalStatus(receipt.eventId)
                    check(f.entered.await(5, TimeUnit.SECONDS))
                    check(f.jarvis.execute(MockJarvis.Command.STOP, true, true) == MockJarvis.Outcome.CANCELLED)
                    f.resume.countDown(); pending.result()
                    check(f.jarvis.actionLog().isEmpty())
                    check(f.jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, true) == MockJarvis.Outcome.CANCELLED)
                }
            }
        } finally {
            Files.walk(root).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
        println("CELL-06.3 Lab Integration Harness: $passed JVM PASS; production/Android runtime NOT RUN")
    }
}
