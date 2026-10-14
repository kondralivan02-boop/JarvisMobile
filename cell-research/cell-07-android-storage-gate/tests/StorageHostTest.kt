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
        println("CELL-07.1 HOST: $count PASS; AndroidKeyStore/process death NOT RUN")
    } finally { Files.walk(root).use { it.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) } }
}
