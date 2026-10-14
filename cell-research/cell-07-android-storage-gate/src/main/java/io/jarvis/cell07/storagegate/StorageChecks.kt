package io.jarvis.cell07.storagegate

import android.content.Context
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.jarvis.mobile.cell07.*
import java.nio.file.Files
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.coroutines.*

fun <T> immediate(block: suspend () -> T): T {
    var value: Result<T>? = null
    block.startCoroutine(object : Continuation<T> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(result: Result<T>) { value = result }
    })
    return checkNotNull(value).getOrThrow()
}
class StorageChecks(private val context: Context) {
    fun run(): String {
        check(context.packageName == "io.jarvis.cell07.storagegate")
        check(Looper.myLooper() != Looper.getMainLooper())
        val root = Files.createTempDirectory(context.filesDir.toPath(), "cell071-")
        val alias = "cell071-" + java.util.UUID.randomUUID()
        val path = root.resolve("records.cel")
        fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        var keyCalls = 0
        val factory = {
            keyCalls++
            (keys().getKey(alias, null) as? SecretKey) ?: run {
                check(!Files.exists(path)) { "Missing key: refusing regeneration over history" }
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                    init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                }.generateKey()
            }
        }
        val store = GateStore(path, factory)
        val bridge = ControlledMemoryBridge(store, store.lifecycle)
        val report = StringBuilder(); var passed = 0; var failed = 0
        fun test(name: String, body: () -> Unit) {
            try { body(); passed++; report.append("PASS: $name\n") }
            catch (e: Exception) { failed++; report.append("FAIL: $name [${e.javaClass.simpleName}]\n") }
        }
        fun query() = immediate { bridge.requestContext(MemoryQuery()) }
        try {
            test("default OFF: no key/file") { check(query() == MemoryResult.Off); check(keyCalls == 0 && !Files.exists(path) && !keys().containsAlias(alias)) }
            test("candidate excluded until exact version confirmation") {
                store.enable(); store.candidate("one", "test-only", 2)
                check(query() == MemoryResult.Empty)
                check(runCatching { store.confirm("one", 1) }.isFailure)
                store.confirm("one", 2); check(query() is MemoryResult.Available)
                check(runCatching { store.confirm("one", 2) }.isFailure)
            }
            test("ON OFF ON rejects old epoch") {
                val epoch = store.lifecycle.currentGeneration(); store.disable(); check(query() == MemoryResult.Off)
                store.enable(); check(!store.lifecycle.isGenerationValid(epoch)); check(query() is MemoryResult.Available)
            }
            test("reopen defaults OFF; explicit ON reads persisted confirmation") {
                val reopened = GateStore(path, factory); val b = ControlledMemoryBridge(reopened, reopened.lifecycle)
                check(immediate { b.requestContext(MemoryQuery()) } == MemoryResult.Off)
                reopened.enable(); check((immediate { b.requestContext(MemoryQuery()) } as MemoryResult.Available).records.single().version == 2L)
            }
            test("DELETE removes target and remains OFF") {
                store.candidate("two", "second"); store.confirm("two", 1)
                store.delete("one"); check(query() == MemoryResult.Off); store.enable()
                check((query() as MemoryResult.Available).records.single().id == "two")
            }
            test("tampered ciphertext unavailable; no overwrite") {
                val original = Files.readAllBytes(path); val bad = original.clone(); bad[bad.lastIndex] = (bad.last().toInt() xor 1).toByte()
                try { Files.write(path, bad); check(query() == MemoryResult.Unavailable); check(Files.readAllBytes(path).contentEquals(bad)) }
                finally { Files.write(path, original) }
            }
            test("missing key preserves history and never regenerates") {
                val before = Files.readAllBytes(path); keys().deleteEntry(alias)
                val reopened = GateStore(path, factory); reopened.enable()
                check(immediate { reopened.query(MemoryQuery()) } == MemoryResult.Unavailable)
                check(!keys().containsAlias(alias)); check(Files.readAllBytes(path).contentEquals(before))
            }
            test("WIPE removes main/tmp and permits fresh key after explicit ON") {
                Files.write(path.resolveSibling("records.cel.tmp"), byteArrayOf(1))
                store.wipe(); check(query() == MemoryResult.Off)
                check(!Files.exists(path) && !Files.exists(path.resolveSibling("records.cel.tmp")))
                val fresh = GateStore(path, factory); fresh.enable(); fresh.candidate("new", "new"); fresh.confirm("new", 1)
                check(immediate { ControlledMemoryBridge(fresh, fresh.lifecycle).requestContext(MemoryQuery()) } is MemoryResult.Available)
            }
        } finally {
            keys().deleteEntry(alias)
            Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
        return "CELL-07.1: PASS=$passed FAIL=$failed\n$report\nProcess death: NOT RUN by this same-process suite. No Jarvis/permissions integration.\n"
    }
}
