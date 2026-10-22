package io.jarvis.cell07.storagegate
import io.jarvis.mobile.cell07.*
import java.nio.file.Files
import javax.crypto.KeyGenerator
import kotlin.coroutines.*
private fun <T> run(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(object: Continuation<T> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(value: Result<T>) { result = value }
    })
    return checkNotNull(result).getOrThrow()
}
fun main() {
    val root = Files.createTempDirectory("cell071-host")
    val path = root.resolve("test.cel")
    val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    var calls = 0
    val store = GateStore(path) { calls++; key }
    val bridge = ControlledMemoryBridge(store, store.lifecycle)
    var count = 0
    fun test(name: String, body: () -> Unit) { body(); count++; println("HOST PASS: $name") }
    fun query() = run { bridge.requestContext(MemoryQuery()) }
    try {
        test("default OFF no file/key") { check(query() == MemoryResult.Off && calls == 0 && !Files.exists(path)) }
        test("durable candidate exact version replay") {
            store.enable(); store.candidate("a", "synthetic", 2)
            check(query() == MemoryResult.Empty)
            check(runCatching { store.confirm("a", 1) }.isFailure)
            store.confirm("a", 2); check(query() is MemoryResult.Available)
            check(runCatching { store.confirm("a", 2) }.isFailure)
        }
        test("ON OFF ON invalidates epoch") {
            val epoch = store.lifecycle.currentGeneration(); store.disable(); check(query() == MemoryResult.Off)
            store.enable(); check(!store.lifecycle.isGenerationValid(epoch))
        }
        test("new instance default OFF then decrypt persisted record") {
            val reopened = GateStore(path) { key }
            check(run { reopened.query(MemoryQuery()) } == MemoryResult.Off)
            reopened.enable(); check((run { reopened.query(MemoryQuery()) } as MemoryResult.Available).records.single().version == 2L)
        }
        test("tamper fail closed; bytes preserved") {
            val good = Files.readAllBytes(path); val bad = good.clone(); bad[bad.lastIndex] = (bad.last().toInt() xor 1).toByte()
            try { Files.write(path,bad); check(query() == MemoryResult.Unavailable); check(Files.readAllBytes(path).contentEquals(bad)) }
            finally { Files.write(path,good) }
        }
        test("DELETE removes only target; OFF until explicit enable") {
            store.candidate("b","second"); store.confirm("b",1); store.delete("a")
            check(query() == MemoryResult.Off); store.enable(); check((query() as MemoryResult.Available).records.single().id == "b")
        }
        test("failed erase stays DELETING and rejects enable") {
            val dir = root.resolve("bad.cel"); Files.createDirectory(dir); Files.write(dir.resolve("child"),byteArrayOf(1))
            val failed = GateStore(dir) { key }; failed.enable()
            check(runCatching { failed.wipe() }.isFailure); check(runCatching { failed.enable() }.isFailure)
            check(run { failed.query(MemoryQuery()) } == MemoryResult.Off)
        }
        test("WIPE main and staging file") {
            Files.write(path.resolveSibling("test.cel.tmp"),byteArrayOf(1)); store.wipe()
            check(query() == MemoryResult.Off && !Files.exists(path) && !Files.exists(path.resolveSibling("test.cel.tmp")))
        }
        test("candidate before confirmed record does not consume context limit") {
            store.enable()
            store.candidate("draft-first", "unconfirmed")
            store.candidate("confirmed-later", "confirmed")
            store.confirm("confirmed-later", 1)
            val result = run { bridge.requestContext(MemoryQuery(limit = 1)) }
            check(result is MemoryResult.Available) { "Earlier candidate hid a confirmed record" }
            check(result.records.map { it.id } == listOf("confirmed-later"))
        }
        test("DELETE at OFF cannot write or invalidate the stored records") {
            store.disable()
            val before = Files.readAllBytes(path)
            val epoch = store.lifecycle.currentGeneration()
            check(runCatching { store.delete("confirmed-later") }.isFailure)
            check(Files.readAllBytes(path).contentEquals(before))
            check(store.lifecycle.currentGeneration() == epoch)
            store.enable()
            check((query() as MemoryResult.Available).records.single().id == "confirmed-later")
        }
        test("invalid query limit fails before decryption") {
            var forbiddenKeyCalls = 0
            val unopened = GateStore(path) { forbiddenKeyCalls++; key }
            unopened.enable()
            for (limit in listOf(0, -1, 129)) {
                check(runCatching { run { unopened.query(MemoryQuery(limit = limit)) } }.isFailure)
            }
            check(forbiddenKeyCalls == 0)
        }
        println("CELL-07.1 HOST: $count PASS; AndroidKeyStore/process death NOT RUN")
    } finally { Files.walk(root).use { it.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) } }
}
