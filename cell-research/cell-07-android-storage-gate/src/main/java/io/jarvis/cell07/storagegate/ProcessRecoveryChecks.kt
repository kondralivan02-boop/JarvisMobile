package io.jarvis.cell07.storagegate

import io.jarvis.mobile.cell07.*
import io.jarvis.mobile.cellresearch.AtomicPrivateFileJournal
import io.jarvis.cell.adaptergate.InterruptedWriteProbe
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKey
import kotlin.coroutines.*

interface RecoveryKeys {
    fun exists(): Boolean
    fun getOrCreate(allowCreate: Boolean): SecretKey
    fun remove()
}
enum class RecoveryMode { READ, OFF, DELETE, WIPE, INTERRUPTED, TAMPERED, MISSING_KEY }

/** TEST ONLY, same protocol on host and Android. Never confirms a real user instruction. */
class ProcessRecoveryChecks(
    private val root: Path,
    private val keys: RecoveryKeys,
    private val processToken: String
) {
    private val path = root.resolve("records.cel")
    private val marker = root.resolve("checkpoint.properties")
    private val diskMarker = AtomicPrivateFileJournal(marker)
    private var pending: Future<*>? = null
    private var keyCalls = 0
    private fun store(allowCreate: Boolean): GateStore = GateStore(path) {
        keyCalls++
        check(allowCreate || keys.exists())
        // Never create a replacement key for existing ciphertext.
        keys.getOrCreate(allowCreate && !Files.exists(path))
    }
    private fun readCheckpoint(): Properties = Properties().apply {
        load(ByteArrayInputStream(checkNotNull(diskMarker.read()) { "No prepared checkpoint" }))
    }
    private fun writeCheckpoint(mode: RecoveryMode) {
        val properties = Properties().apply {
            setProperty("mode", mode.name); setProperty("process", processToken)
        }
        val output = ByteArrayOutputStream()
        properties.store(output, "Synthetic test metadata only")
        diskMarker.replace(output.toByteArray())
    }
    private fun <T> run(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<T>) { outcome = result }
        })
        return checkNotNull(outcome) { "Only immediate test provider supported" }.getOrThrow()
    }
    private fun snapshot(store: GateStore): MemoryResult = run {
        ControlledMemoryBridge(store, store.lifecycle).requestContext(MemoryQuery())
    }
    @Synchronized fun prepare(mode: RecoveryMode): String {
        check(!Files.exists(root) && !keys.exists()) { "Existing checkpoint: cleanup explicitly first" }
        Files.createDirectories(root)
        val store = store(true)
        store.enable(); store.candidate("baseline", "synthetic baseline", 2); store.confirm("baseline", 2)
        when (mode) {
            RecoveryMode.READ -> store.candidate("draft", "synthetic candidate", 7)
            RecoveryMode.OFF -> store.disable()
            RecoveryMode.DELETE -> {
                store.candidate("keep", "synthetic survivor", 3); store.confirm("keep", 3)
                store.delete("baseline")
            }
            RecoveryMode.WIPE -> store.wipe()
            RecoveryMode.TAMPERED -> {
                val bytes = Files.readAllBytes(path)
                bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
                Files.write(path, bytes)
            }
            RecoveryMode.MISSING_KEY -> keys.remove()
            RecoveryMode.INTERRUPTED -> Unit
        }
        writeCheckpoint(mode)
        if (mode == RecoveryMode.INTERRUPTED) {
            InterruptedWriteProbe.arm(path)
            val executor = Executors.newSingleThreadExecutor { job ->
                Thread(job, "cell072-paused-test-write").apply { isDaemon = true }
            }
            pending = executor.submit { store.candidate("uncommitted", "synthetic unacknowledged") }
            executor.shutdown()
            check(InterruptedWriteProbe.awaitPaused()) { "Writer did not reach actual tmp flush" }
            check(Files.isRegularFile(path.resolveSibling("records.cel.tmp")))
        }
        return "CELL072_PREPARED ${mode.name}; runtime verification NOT RUN; terminate process before verify"
    }
    @Synchronized fun verify(mode: RecoveryMode): String {
        val metadata = readCheckpoint()
        check(metadata.getProperty("mode") == mode.name)
        check(metadata.getProperty("process") != processToken) { "Same process: recreation is not process death" }
        val store = store(false)
        val callsBefore = keyCalls
        check(snapshot(store) == MemoryResult.Off)
        check(keyCalls == callsBefore) { "OFF accessed key" }
        // Never restore ON automatically; explicit enable only within isolated test.
        store.enable()
        when (mode) {
            RecoveryMode.TAMPERED, RecoveryMode.MISSING_KEY -> {
                val before = Files.readAllBytes(path)
                check(snapshot(store) == MemoryResult.Unavailable)
                check(Files.readAllBytes(path).contentEquals(before))
                check(runCatching { store.candidate("overwrite", "not allowed") }.isFailure)
                check(Files.readAllBytes(path).contentEquals(before))
                if (mode == RecoveryMode.MISSING_KEY) check(!keys.exists())
            }
            RecoveryMode.WIPE -> {
                check(!Files.exists(path) && !Files.exists(path.resolveSibling("records.cel.tmp")))
                check(snapshot(store) == MemoryResult.Empty)
                check(keyCalls == callsBefore) // Empty journal needs no key initialization.
            }
            RecoveryMode.DELETE -> {
                val records = (snapshot(store) as MemoryResult.Available).records
                check(records.map { it.id } == listOf("keep"))
                check(records.single().version == 3L)
                check(runCatching { store.confirm("baseline", 2) }.isFailure)
                check((snapshot(store) as MemoryResult.Available).records == records)
            }
            RecoveryMode.READ -> {
                val records = (snapshot(store) as MemoryResult.Available).records
                check(records.any { it.id == "baseline" && it.version == 2L && it.status == MemoryStatus.CONFIRMED })
                check(runCatching { store.confirm("baseline", 2) }.isFailure) // No confirmation replay.
                if (records.none { it.id == "draft" }) {
                    check(runCatching { store.confirm("draft", 6) }.isFailure)
                    store.confirm("draft", 7)
                }
                val confirmed = (snapshot(store) as MemoryResult.Available).records
                check(confirmed.size == 2 && confirmed.single { it.id == "draft" }.version == 7L)
                check(runCatching { store.confirm("draft", 7) }.isFailure)
            }
            RecoveryMode.OFF, RecoveryMode.INTERRUPTED -> {
                val records = (snapshot(store) as MemoryResult.Available).records
                check(records.size == 1 && records.single().id == "baseline" && records.single().version == 2L)
                if (mode == RecoveryMode.INTERRUPTED) {
                    check(Files.isRegularFile(path.resolveSibling("records.cel.tmp")))
                    check(Files.isRegularFile(path.resolveSibling("records.cel.pause")))
                    check(records.none { it.id == "uncommitted" })
                }
            }
        }
        store.disable(); check(snapshot(store) == MemoryResult.Off)
        return "CELL072_VERIFIED ${mode.name}; new process; default OFF; no permissions/actions"
    }
    @Synchronized fun cleanup() {
        if (pending != null) {
            InterruptedWriteProbe.abort()
            // An intentional IOException is expected from the aborted test write.
            try { pending!!.get(10, TimeUnit.SECONDS) }
            catch (_: java.util.concurrent.ExecutionException) { }
            InterruptedWriteProbe.reset(); pending = null
        }
        if (Files.exists(root)) Files.walk(root).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
        keys.remove()
    }
}
