package io.jarvis.cell.adaptergate

import android.content.Context
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.jarvis.mobile.cellresearch.*
import io.jarvis.mobile.cellresearch.adapter.LabMemoryAdapter
import io.jarvis.mobile.cellresearch.contract.*
import io.jarvis.mobile.cellresearch.integration.AdapterMemoryContract
import org.json.JSONObject
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Android-only test coordinator. Own test UID, no Jarvis contexts/action implementations. */
class AndroidAdapterChecks(private val context: Context) {
    companion object {
        val processToken: String = UUID.randomUUID().toString() // New for each real process.
        private const val CHECKPOINT_ALIAS = "cell065_process_checkpoint"
        private var interruptedFuture: CompletableFuture<*>? = null
        private var interruptedAdapter: LabMemoryAdapter? = null
    }
    private fun preflight() {
        check(context.packageName == "io.jarvis.cell.adaptergate")
        check(Looper.myLooper() != Looper.getMainLooper())
    }
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun createKey(alias: String): SecretKey {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return gen.generateKey().also { check(it.encoded == null) }
    }
    private fun event() = VerifiedActionEvent(UUID.randomUUID(), UUID.randomUUID(), 1,
        System.currentTimeMillis(), RouteKind.LOCAL, ActionKind.SET_VOLUME,
        EvidenceKind.STATE_CONFIRMED, "unknown")
    private fun <T> CompletableFuture<T>.await(): T = get(8, TimeUnit.SECONDS)

    private inner class Fixture(
        val directory: Path,
        val alias: String,
        val enabled: AtomicBoolean = AtomicBoolean(true),
        packageName: String = "io.jarvis.mobile.lab",
        allowCreate: Boolean = true
    ) : AutoCloseable {
        val path = directory.resolve("history.cel")
        val broken = AtomicBoolean(false)
        var factoryCalls = 0
        var accesses = 0
        val adapter = LabMemoryAdapter(packageName, enabled::get, {
            check(Looper.myLooper() != Looper.getMainLooper())
            factoryCalls++
            val key = (store().getKey(alias, null) as? SecretKey) ?: run {
                check(allowCreate && !Files.exists(path)) { "Missing test key" }
                createKey(alias)
            }
            val disk = AtomicPrivateFileJournal(path)
            val storage = object : JournalBytes {
                override fun read(): ByteArray? {
                    accesses++; if (broken.get()) throw IOException("injected test IO failure")
                    return disk.read()
                }
                override fun replace(bytes: ByteArray) { accesses++; disk.replace(bytes) }
                override fun erase() { accesses++; disk.erase() }
            }
            ExperienceJournal(storage, key, enabled::get)
        })
        val contract: MemoryContract = AdapterMemoryContract(adapter)
        fun write(receipt: VerifiedActionEvent) = adapter.writeVerified(receipt).await()
        fun status(id: UUID) = contract.confirmationStatus(id).toCompletableFuture().await()
        override fun close() { adapter.close() }
    }

    fun run(): String {
        preflight()
        if (interruptedAdapter != null)
            return "Статус: NOT RUN — сначала закройте процесс с paused write или очистите checkpoint.\n"
        var passed = 0; var failed = 0
        val report = StringBuilder()
        fun test(name: String, body: (Fixture) -> Unit) {
            val root = Files.createTempDirectory(context.filesDir.toPath(), "cell064-")
            val alias = "cell064_test_" + UUID.randomUUID()
            try {
                Fixture(root, alias).use(body)
                passed++; report.append("PASS: $name\n")
            } catch (error: Throwable) {
                failed++; report.append("FAIL: $name [${error.javaClass.simpleName}]\n")
            } finally {
                try { store().deleteEntry(alias); eraseFiles(root) }
                catch (_: Throwable) { failed++; report.append("FAIL: очистка тестового ресурса\n") }
            }
        }
        test("AndroidKeyStore → Adapter → Contract → историческая запись") { f ->
            val receipt = event()
            check(f.write(receipt).value == LabMemoryAdapter.WriteStatus.STORED)
            check(f.status(receipt.eventId).confirmation == Confirmation.CONFIRMED_HISTORICAL)
            check(f.contract.readHistory(32).toCompletableFuture().await().entries.single().eventId == receipt.eventId)
        }
        test("close → CLOSED → reopen с тем же ключом и файлом") { f ->
            val receipt = event(); check(f.write(receipt).value == LabMemoryAdapter.WriteStatus.STORED)
            f.close()
            check(f.adapter.readVerified().await().availability == LabMemoryAdapter.Availability.CLOSED)
            Fixture(f.directory, f.alias, allowCreate = false).use { reopened ->
                check(reopened.status(receipt.eventId).confirmation == Confirmation.CONFIRMED_HISTORICAL)
            }
        }
        test("OFF: ноль factory/storage, нет ключа или файла") { f ->
            f.enabled.set(false)
            check(f.write(event()).availability == LabMemoryAdapter.Availability.OFF)
            check(f.status(UUID.randomUUID()).confirmation == Confirmation.UNKNOWN)
            check(f.factoryCalls == 0 && f.accesses == 0 && !store().containsAlias(f.alias))
            check(!Files.exists(f.path))
        }
        test("Ошибка storage: UNKNOWN/UNAVAILABLE, без исключения наружу") { f ->
            f.broken.set(true)
            check(f.write(event()).availability == LabMemoryAdapter.Availability.UNAVAILABLE)
            check(f.status(UUID.randomUUID()).confirmation == Confirmation.UNKNOWN)
        }
        test("Удалённый ключ: не регенерировать поверх прежней истории") { f ->
            val receipt = event(); check(f.write(receipt).value == LabMemoryAdapter.WriteStatus.STORED)
            val bytes = Files.readAllBytes(f.path); f.close(); store().deleteEntry(f.alias)
            Fixture(f.directory, f.alias, allowCreate = false).use { missing ->
                val result = missing.status(receipt.eventId)
                check(result.availability == MemoryAvailability.UNAVAILABLE && result.confirmation == Confirmation.UNKNOWN)
                check(!store().containsAlias(f.alias) && Files.readAllBytes(f.path).contentEquals(bytes))
            }
        }
        test("Повреждённый ciphertext: UNKNOWN и нет перезаписи") { f ->
            val receipt = event(); check(f.write(receipt).value == LabMemoryAdapter.WriteStatus.STORED)
            val bytes = Files.readAllBytes(f.path)
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte(); Files.write(f.path, bytes)
            val result = f.status(receipt.eventId)
            check(result.availability == MemoryAvailability.UNAVAILABLE && result.confirmation == Confirmation.UNKNOWN)
            check(Files.readAllBytes(f.path).contentEquals(bytes))
        }
        test("non-Lab: нет доступа к Android factory") { f ->
            Fixture(f.directory, f.alias, packageName = "io.jarvis.mobile").use { nonLab ->
                check(nonLab.status(UUID.randomUUID()).confirmation == Confirmation.UNKNOWN)
                check(nonLab.factoryCalls == 0 && nonLab.accesses == 0 && !store().containsAlias(f.alias))
            }
        }
        return "Статус: ${if (failed == 0 && passed == 7) "PASS" else "FAIL"}; PASS=$passed; FAIL=$failed\n" +
            report + "\nProcess death recovery: NOT RUN в обычном прогоне. Используйте отдельные фазы.\n"
    }

    private val checkpointDir get() = context.filesDir.toPath().resolve("cell065-checkpoint")
    private val marker get() = checkpointDir.resolve("checkpoint.json")

    /** Persist ONLY after the acknowledged encrypted write. No automatic process termination. */
    fun prepareRecovery(interrupted: Boolean = false): String {
        preflight()
        check(!Files.exists(marker) && !store().containsAlias(CHECKPOINT_ALIAS)) { "Existing checkpoint" }
        Files.createDirectories(checkpointDir)
        val receipt = event()
        Fixture(checkpointDir, CHECKPOINT_ALIAS).use {
            check(it.write(receipt).value == LabMemoryAdapter.WriteStatus.STORED)
            check(it.status(receipt.eventId).confirmation == Confirmation.CONFIRMED_HISTORICAL)
        }
        val candidate = event()
        val data = JSONObject().put("process", processToken).put("event", receipt.eventId.toString())
            .put("session", receipt.sessionId.toString()).put("time", receipt.createdAtMs)
            .put("mode", if (interrupted) "interrupted" else "committed")
            .put("candidate", candidate.eventId.toString())
        val file = AtomicFile(marker.toFile()); val out = file.startWrite()
        try { out.write(data.toString().toByteArray()); file.finishWrite(out) }
        catch (error: Exception) { file.failWrite(out); throw error }
        if (interrupted) {
            val paused = Fixture(checkpointDir, CHECKPOINT_ALIAS, allowCreate = false)
            interruptedAdapter = paused.adapter
            InterruptedWriteProbe.arm(paused.path)
            interruptedFuture = paused.adapter.writeVerified(candidate)
            check(InterruptedWriteProbe.awaitPaused()) { "Write did not reach the test pause" }
            check(!requireNotNull(interruptedFuture).isDone)
            check(Files.isRegularFile(paused.path.resolveSibling("history.cel.tmp")))
            return "Статус: PREPARED — запись остановлена после flush encrypted .tmp, до atomic rename.\n" +
                "Теперь закройте тестовый процесс. Interrupted recovery ещё NOT RUN.\n"
        }
        return "Статус: PREPARED — process recovery ещё NOT RUN.\n" +
            "Нажмите «Закрыть тестовый процесс», затем снова откройте gate и проверьте восстановление.\n"
    }

    fun verifyRecovery(): String {
        preflight()
        check(Files.isRegularFile(marker) && Files.size(marker) <= 4096)
        val data = JSONObject(String(Files.readAllBytes(marker), Charsets.UTF_8))
        if (data.getString("process") == processToken)
            return "Статус: NOT RUN — процесс не сменился. Пересоздания Activity недостаточно.\n"
        val id = UUID.fromString(data.getString("event"))
        check(store().containsAlias(CHECKPOINT_ALIAS)) // Never recreate a key during recovery.
        val baseline = VerifiedActionEvent(id, UUID.fromString(data.getString("session")), 1,
            data.getLong("time"), RouteKind.LOCAL, ActionKind.SET_VOLUME, EvidenceKind.STATE_CONFIRMED, "unknown")
        val historyPath = checkpointDir.resolve("history.cel")
        val before = Files.readAllBytes(historyPath)
        Fixture(checkpointDir, CHECKPOINT_ALIAS, allowCreate = false).use {
            check(it.status(id).confirmation == Confirmation.CONFIRMED_HISTORICAL)
            check(it.contract.readHistory(32).toCompletableFuture().await().entries.single().eventId == id)
        }
        val notes = StringBuilder("PASS: write → настоящий новый процесс → read прежним ключом\n")
        if (data.getString("mode") == "interrupted") {
            check(String(Files.readAllBytes(historyPath.resolveSibling("history.cel.pause"))) == "flushed-before-rename")
            check(Files.isRegularFile(historyPath.resolveSibling("history.cel.tmp")))
            Fixture(checkpointDir, CHECKPOINT_ALIAS, allowCreate = false).use {
                check(it.status(UUID.fromString(data.getString("candidate"))).confirmation == Confirmation.UNKNOWN)
            }
            notes.append("PASS: interrupted pre-rename write не заменил committed history; candidate UNKNOWN\n")
            notes.append("INFO: encrypted orphan .tmp остаётся до явной очистки checkpoint; не восстановлен как history\n")
        } else notes.append("NOT RUN: interrupted write — нужен отдельный прогон подготовки прерванной записи\n")
        repeat(3) {
            Fixture(checkpointDir, CHECKPOINT_ALIAS, allowCreate = false).use { reopened ->
                check(reopened.contract.readHistory(32).toCompletableFuture().await().entries.single().eventId == id)
                check(reopened.write(baseline).value == LabMemoryAdapter.WriteStatus.NOT_STORED)
            }
        }
        check(Files.readAllBytes(historyPath).contentEquals(before))
        notes.append("PASS: три повторных reopen/duplicate receipts — одна запись, без перезаписи\n")
        Fixture(checkpointDir, CHECKPOINT_ALIAS, enabled = AtomicBoolean(false), allowCreate = false).use {
            check(it.status(id).confirmation == Confirmation.UNKNOWN)
            check(it.write(event()).availability == LabMemoryAdapter.Availability.OFF)
            check(it.factoryCalls == 0 && it.accesses == 0)
        }
        notes.append("PASS: OFF после recovery — zero factory/storage, UNKNOWN\n")
        // Negative key test in an isolated COPY: keep the recovery checkpoint reusable.
        val missingDir = Files.createTempDirectory(context.filesDir.toPath(), "cell065-missing-")
        val missingAlias = "cell065_absent_" + UUID.randomUUID()
        try {
            Files.write(missingDir.resolve("history.cel"), before)
            check(!store().containsAlias(missingAlias))
            Fixture(missingDir, missingAlias, allowCreate = false).use {
                check(it.status(id).confirmation == Confirmation.UNKNOWN)
                check(it.write(event()).availability == LabMemoryAdapter.Availability.UNAVAILABLE)
            }
            check(!store().containsAlias(missingAlias))
            check(Files.readAllBytes(missingDir.resolve("history.cel")).contentEquals(before))
        } finally { eraseFiles(missingDir) }
        notes.append("PASS: отсутствующий ключ для old ciphertext — не регенерирован, bytes сохранены\n")
        return "Статус: PASS — ${data.getString("mode")} recovery gate\n$notes"
    }

    fun clearRecovery(): String {
        preflight()
        if (interruptedAdapter != null) {
            InterruptedWriteProbe.abort()
            interruptedFuture?.get(8, TimeUnit.SECONDS)
            interruptedAdapter?.close()
            interruptedAdapter = null; interruptedFuture = null
            InterruptedWriteProbe.reset()
        }
        store().deleteEntry(CHECKPOINT_ALIAS)
        if (Files.exists(checkpointDir)) eraseFiles(checkpointDir)
        return "Статус: CLEARED — удалён только тестовый checkpoint.\n"
    }
    fun checkpointExists(): Boolean = Files.isRegularFile(marker)
    private fun eraseFiles(root: Path) {
        Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }
}
