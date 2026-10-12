package io.jarvis.cell.runtimegate

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.jarvis.mobile.cellresearch.*
import io.jarvis.mobile.cellresearch.android.LabExperienceFactory
import io.jarvis.mobile.cellresearch.android.LabExperienceRuntime
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Real Android instrumentation; no fake Keystore or host-JVM fallback. */
class CellRuntimeInstrumentation : Instrumentation() {
    private val factoryAlias = "cell_lab_experience_v1"
    private lateinit var testRoot: Path
    private val ownedAliases = mutableListOf<String>()
    private val prefsNames = mutableListOf<String>()
    private val writers = mutableListOf<BoundedExperienceWriter>()

    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }

    override fun onStart() {
        var passed = 0
        var failed = 0
        val report = StringBuilder()
        try {
            // This invariant is checked BEFORE key/file cleanup. Never run in Jarvis UID.
            check(targetContext.packageName == "io.jarvis.cell.runtimegate")
            check(Looper.myLooper() != Looper.getMainLooper())
            testRoot = Files.createTempDirectory(targetContext.filesDir.toPath(), "cell-runtime-")
            val cases = listOf<Pair<String, () -> Unit>>(
                "AndroidKeyStore AES-256-GCM journal roundtrip" to ::roundtrip,
                "tampered ciphertext fails closed" to ::tampered,
                "lost key preserves unreadable ciphertext" to ::missingKey,
                "default OFF creates neither key nor journal" to ::off,
                "non-Lab cannot enable factory or runtime" to ::nonLab,
                "ON write OFF erase ON rejects stale queued events" to ::lifecycle,
                "writer close rejects future writes and erase" to ::closedWriter
            )
            for ((name, test) in cases) {
                try {
                    test()
                    passed++
                    report.append("PASS: ").append(name).append('\n')
                } catch (error: Throwable) {
                    failed++
                    // Report exception type only; never ciphertext, key or user data.
                    report.append("FAIL: ").append(name).append(" [")
                        .append(error.javaClass.simpleName).append("]\n")
                } finally {
                    try { cleanCase() } catch (_: Throwable) {
                        failed++
                        report.append("FAIL: isolated test cleanup\n")
                    }
                }
            }
        } catch (error: Throwable) {
            failed++
            report.append("FAIL: runtime prerequisites [").append(error.javaClass.simpleName).append("]\n")
        } finally {
            if (::testRoot.isInitialized) {
                try {
                    Files.walk(testRoot).use { paths ->
                        paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                    }
                } catch (_: Throwable) { failed++; report.append("FAIL: private directory cleanup\n") }
            }
        }
        finish(if (failed == 0 && passed == 7) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply {
                putString("stream", report.toString())
                putInt("cell_pass", passed)
                putInt("cell_fail", failed)
                putString("cell_status", if (failed == 0 && passed == 7) "PASS" else "FAIL")
                putString("cell_source", "a0f809afad99e8a3098df7eda86985d0afedca03")
            })
    }

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun createKey(): SecretKey {
        val alias = "cell-runtime-test-" + UUID.randomUUID()
        ownedAliases.add(alias)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey().also { check(it.encoded == null) }
    }

    private fun event(id: Long) = VerifiedActionEvent(UUID.randomUUID(), UUID.randomUUID(), id,
        System.currentTimeMillis(), RouteKind.LOCAL, ActionKind.SET_FLASHLIGHT,
        EvidenceKind.STATE_CONFIRMED, "unknown")

    private fun roundtrip() {
        val key = createKey()
        val path = testRoot.resolve("roundtrip.cel")
        val journal = ExperienceJournal(AtomicPrivateFileJournal(path), key, { true })
        val first = event(1)
        check(journal.append(first))
        val encrypted = Files.readAllBytes(path)
        val reloaded = store().getKey(ownedAliases.last(), null) as SecretKey
        check(ExperienceJournal(AtomicPrivateFileJournal(path), reloaded, { true })
            .historicalSnapshot() == listOf(first))
        check(journal.append(event(2)))
        // Header (7 bytes) followed by the provider-generated 12-byte IV.
        check(!encrypted.copyOfRange(7, 19).contentEquals(Files.readAllBytes(path).copyOfRange(7, 19)))
        check(journal.historicalSnapshot().size == 2)
    }

    private fun tampered() {
        val path = testRoot.resolve("tampered.cel")
        val journal = ExperienceJournal(AtomicPrivateFileJournal(path), createKey(), { true })
        check(journal.append(event(3)))
        val bytes = Files.readAllBytes(path)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        Files.write(path, bytes)
        var rejected = false
        try { journal.historicalSnapshot() } catch (_: CorruptExperienceJournal) { rejected = true }
        check(rejected)
        check(!SafeExperienceObserver(journal).onVerifiedOutcome(event(4)))
        check(Files.readAllBytes(path).contentEquals(bytes))
    }

    /** Real context/files/Keystore UID; only package-name boundary is substituted. */
    private inner class IsolatedContext(
        private val pretendPackage: String,
        private val prefix: String = UUID.randomUUID().toString(),
        private val rejectPreferences: Boolean = false
    ) : ContextWrapper(targetContext) {
        var reads = 0
        override fun getApplicationContext(): Context = this
        override fun getPackageName(): String = pretendPackage
        override fun getFilesDir() = testRoot.toFile()
        override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
            reads++
            check(!rejectPreferences)
            val isolated = "cell-runtime-" + prefix + "-" + name
            if (isolated !in prefsNames) prefsNames.add(isolated)
            return targetContext.getSharedPreferences(isolated, mode)
        }
        fun enabled(on: Boolean) {
            check(getSharedPreferences("cell_lab_experiment", Context.MODE_PRIVATE).edit()
                .putBoolean("cell_history_enabled", on).commit())
        }
    }

    private fun factoryContext(): IsolatedContext {
        check(!store().containsAlias(factoryAlias)) { "Unexpected test-host key; refusing overwrite" }
        ownedAliases.add(factoryAlias)
        return IsolatedContext("io.jarvis.mobile.lab")
    }

    private fun missingKey() {
        val context = factoryContext()
        context.enabled(true)
        val first = requireNotNull(LabExperienceFactory.createIfEnabled(context)).also { writers.add(it) }
        check(first.offer(event(5)))
        first.close(); check(first.awaitTerminationForTest(5000))
        check(first.counters().saved == 1)
        val path = testRoot.resolve("cell_research/verified_history.cel")
        val before = Files.readAllBytes(path)
        store().deleteEntry(factoryAlias)
        check(store().getKey(factoryAlias, null) == null)
        // Actual factory recreates a key; it must not silently replace old ciphertext.
        val second = requireNotNull(LabExperienceFactory.createIfEnabled(context)).also { writers.add(it) }
        check(second.offer(event(6)))
        second.close(); check(second.awaitTerminationForTest(5000))
        check(second.counters().saved == 0 && second.counters().dropped == 1)
        check(Files.readAllBytes(path).contentEquals(before))
    }

    private fun off() {
        val context = factoryContext() // No flag is stored: default must be OFF.
        check(LabExperienceFactory.createIfEnabled(context) == null)
        LabExperienceRuntime.open(context).use { check(!it.storageReady) }
        check(!store().containsAlias(factoryAlias))
        check(!Files.exists(testRoot.resolve("cell_research")))
    }

    private fun nonLab() {
        val context = IsolatedContext("io.jarvis.mobile", rejectPreferences = true)
        check(!store().containsAlias(factoryAlias))
        check(LabExperienceFactory.createIfEnabled(context) == null)
        LabExperienceRuntime.open(context).use { check(!it.storageReady) }
        check(context.reads == 0)
        check(!store().containsAlias(factoryAlias))
        check(!Files.exists(testRoot.resolve("cell_research")))
    }

    private fun lifecycle() {
        val enabled = AtomicBoolean(true)
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val pause = AtomicBoolean(false)
        val path = testRoot.resolve("lifecycle.cel")
        val disk = AtomicPrivateFileJournal(path)
        val controlled = object : JournalBytes {
            override fun read(): ByteArray? {
                if (pause.compareAndSet(true, false)) {
                    entered.countDown()
                    check(resume.await(5, TimeUnit.SECONDS))
                }
                return disk.read()
            }
            override fun replace(bytes: ByteArray) = disk.replace(bytes)
            override fun erase() = disk.erase()
        }
        val journal = ExperienceJournal(controlled, createKey(), { enabled.get() })
        val writer = BoundedExperienceWriter(SafeExperienceObserver(journal), { enabled.get() })
            .also { writers.add(it) }
        try {
            check(writer.offer(event(10)))
            await { writer.counters().saved == 1 }
            pause.set(true)
            check(writer.offer(event(11)))
            check(entered.await(5, TimeUnit.SECONDS))
            check(writer.offer(event(12))) // Queued before deletion.
            enabled.set(false)
            check(!writer.offer(event(13)))
            val erased = writer.eraseHistoryAsync()
            check(!erased.isDone) // Cannot acknowledge deletion before the in-flight write.
            resume.countDown()
            check(erased.get(5, TimeUnit.SECONDS))
            check(!Files.exists(path) && !Files.exists(path.resolveSibling("lifecycle.cel.tmp")))
            enabled.set(true)
            val fresh = event(14)
            check(writer.offer(fresh))
            await { journal.historicalSnapshot() == listOf(fresh) }
            writer.close(); check(writer.awaitTerminationForTest(5000))
            check(journal.historicalSnapshot() == listOf(fresh))
        } finally { resume.countDown() }
    }

    private fun closedWriter() {
        val journal = ExperienceJournal(AtomicPrivateFileJournal(testRoot.resolve("closed.cel")),
            createKey(), { true })
        val writer = BoundedExperienceWriter(SafeExperienceObserver(journal), { true })
            .also { writers.add(it) }
        writer.close(); check(writer.awaitTerminationForTest(5000))
        check(!writer.offer(event(15)))
        check(!writer.eraseHistoryAsync().get(5, TimeUnit.SECONDS))
        check(!Files.exists(testRoot.resolve("closed.cel")))
    }

    private fun await(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out" }
            Thread.sleep(10) // Only instrumentation worker, never UI/voice/action thread.
        }
    }

    private fun cleanCase() {
        for (writer in writers) {
            writer.close()
            check(writer.awaitTerminationForTest(6000))
        }
        writers.clear()
        val keys = store()
        for (alias in ownedAliases) keys.deleteEntry(alias)
        ownedAliases.clear()
        for (name in prefsNames) check(targetContext.deleteSharedPreferences(name))
        prefsNames.clear()
        Files.walk(testRoot).use { paths ->
            paths.filter { it != testRoot }.sorted(Comparator.reverseOrder())
                .forEach { Files.deleteIfExists(it) }
        }
    }
}
