package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.cell07.MemoryBridgeContract
import io.jarvis.mobile.cell07.MemoryQuery
import io.jarvis.mobile.cell07.MemoryResult
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

fun main() {
    var assertions = 0
    fun verify(ok: Boolean, message: String) { check(ok) { message }; assertions++ }
    val created = AtomicInteger()
    val disabled = CognitiveCellBridge.runtimeEntry {
        created.incrementAndGet()
        error("disabled runtime must never evaluate CELL bridge")
    }
    verify(!CognitiveCellBridge.LIVE_INTEGRATION_ENABLED, "default must stay OFF")
    verify(disabled == CognitiveCellBridge.RuntimeVerdict.Disabled, "runtime verdict must be disabled")
    verify(created.get() == 0, "disabled runtime touched provider")

    val callerThread = Thread.currentThread()
    var workerThread: Thread? = null
    val queries = AtomicInteger()
    val testBridge = object : MemoryBridgeContract {
        override suspend fun requestContext(query: MemoryQuery): MemoryResult {
            queries.incrementAndGet()
            workerThread = Thread.currentThread()
            check(query.scope == "USER" && query.limit == 2)
            return MemoryResult.Empty
        }
    }
    val future = CognitiveCellBridge.inspectReadOnly({ testBridge }, MemoryQuery("USER", 2))
    verify(future.get(5, TimeUnit.SECONDS) == MemoryResult.Empty, "read result")
    verify(queries.get() == 1, "one read")
    verify(workerThread !== callerThread, "read ran on calling thread")
    verify(workerThread?.name == "jarvis-cell-readonly-lab", "wrong worker")

    val factoryFailure = CognitiveCellBridge.inspectReadOnly(
        { throw IllegalStateException("no provider") }, MemoryQuery()
    ).get(5, TimeUnit.SECONDS)
    verify(factoryFailure == MemoryResult.Unavailable, "provider failure must fail closed")

    val queryFailure = CognitiveCellBridge.inspectReadOnly(
        { object : MemoryBridgeContract {
            override suspend fun requestContext(query: MemoryQuery): MemoryResult =
                error("read failed")
        } }, MemoryQuery()
    ).get(5, TimeUnit.SECONDS)
    verify(queryFailure == MemoryResult.Unavailable, "read failure must fail closed")

    var continuation: Continuation<MemoryResult>? = null
    val awaiting = CountDownLatch(1)
    val asyncBridge = object : MemoryBridgeContract {
        override suspend fun requestContext(query: MemoryQuery): MemoryResult = suspendCoroutine { c ->
            continuation = c
            awaiting.countDown()
        }
    }
    val suspended = CognitiveCellBridge.inspectReadOnly({ asyncBridge }, MemoryQuery())
    verify(awaiting.await(5, TimeUnit.SECONDS), "suspend never reached")
    verify(!suspended.isDone, "suspended read unexpectedly complete")
    continuation!!.resume(MemoryResult.Off)
    verify(suspended.get(5, TimeUnit.SECONDS) == MemoryResult.Off, "suspended result")
    println("COGNITIVE CELL LAB BRIDGE JVM: PASS; assertions=$assertions")
}
