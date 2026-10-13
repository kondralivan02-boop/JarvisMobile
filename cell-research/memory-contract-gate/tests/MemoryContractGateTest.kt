package io.jarvis.mobile.cellresearch.contract

import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

object MemoryContractGateTest {
    private var passed = 0
    private val id = UUID.randomUUID()
    private class FakeMemory : MemoryContract {
        var reads = 0
        var statuses = 0
        var lastLimit = -1
        var history = CompletableFuture.completedFuture(HistorySnapshot(MemoryAvailability.AVAILABLE))
        var status = CompletableFuture.completedFuture(HistoricalConfirmation(id, MemoryAvailability.AVAILABLE))
        override fun readHistory(limit: Int): CompletableFuture<HistorySnapshot> {
            reads++; lastLimit = limit; return history
        }
        override fun confirmationStatus(eventId: UUID): CompletableFuture<HistoricalConfirmation> {
            statuses++; return status
        }
    }
    private fun <T> CompletableFuture<T>.result(): T = get(2, TimeUnit.SECONDS)
    private fun test(name: String, body: () -> Unit) { body(); passed++; println("PASS: $name") }
    private fun confirmed() = HistoricalConfirmation(id, MemoryAvailability.AVAILABLE, Confirmation.CONFIRMED_HISTORICAL)

    @JvmStatic fun main(args: Array<String>) {
        test("contract exposes only two read methods and no execution capability") {
            val methods = MemoryContract::class.java.declaredMethods
            check(methods.map { it.name }.toSet() == setOf("readHistory", "confirmationStatus"))
            check(methods.all { it.returnType == java.util.concurrent.CompletionStage::class.java })
            check(methods.flatMap { it.parameterTypes.toList() }.toSet() == setOf(Int::class.javaPrimitiveType, UUID::class.java))
        }
        test("missing confirmation is UNKNOWN") {
            check(HistoricalEntry(id, 1, HistoricalKind.FLASHLIGHT).confirmation == Confirmation.UNKNOWN)
            val memory = FakeMemory()
            val jarvis = MockJarvis({ true }, { memory })
            check(jarvis.historicalStatus(id).result().confirmation == Confirmation.UNKNOWN)
        }
        test("OFF preserves baseline for authorized unauthorized consent and STOP") {
            val off = MockJarvis(memory = { error("OFF must not open memory") })
            val baseline = MockJarvis()
            val commands = listOf(
                Triple(MockJarvis.Command.GREETING, false, false),
                Triple(MockJarvis.Command.FLASHLIGHT, false, true),
                Triple(MockJarvis.Command.FLASHLIGHT, true, false),
                Triple(MockJarvis.Command.FLASHLIGHT, true, true),
                Triple(MockJarvis.Command.STOP, true, true),
                Triple(MockJarvis.Command.FLASHLIGHT, true, true))
            for ((command, authorized, consent) in commands)
                check(off.execute(command, authorized, consent) == baseline.execute(command, authorized, consent))
            check(off.actionLog() == baseline.actionLog())
            check(off.previewHistory().result().availability == MemoryAvailability.OFF)
            check(off.historicalStatus(id).result().confirmation == Confirmation.UNKNOWN)
        }
        test("confirmed history cannot authorize an Android action") {
            val memory = FakeMemory().apply { status = CompletableFuture.completedFuture(confirmed()) }
            val jarvis = MockJarvis({ true }, { memory })
            check(jarvis.historicalStatus(id).result().confirmation == Confirmation.CONFIRMED_HISTORICAL)
            check(jarvis.execute(MockJarvis.Command.FLASHLIGHT, false, true) == MockJarvis.Outcome.BLOCKED)
            check(jarvis.actionLog().isEmpty())
        }
        test("confirmed history cannot replace user consent") {
            val memory = FakeMemory().apply { status = CompletableFuture.completedFuture(confirmed()) }
            val jarvis = MockJarvis({ true }, { memory })
            jarvis.historicalStatus(id).result()
            check(jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, false) == MockJarvis.Outcome.BLOCKED)
        }
        test("reading history initiates no actions") {
            val memory = FakeMemory().apply {
                history = CompletableFuture.completedFuture(HistorySnapshot(MemoryAvailability.AVAILABLE,
                    listOf(HistoricalEntry(id, 1, HistoricalKind.FLASHLIGHT, Confirmation.CONFIRMED_HISTORICAL))))
            }
            val jarvis = MockJarvis({ true }, { memory })
            check(jarvis.previewHistory().result().entries.size == 1)
            check(jarvis.actionLog().isEmpty())
        }
        test("command execution does not access or wait for memory") {
            val jarvis = MockJarvis({ true }, { error("command must never request memory") })
            check(jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, true) == MockJarvis.Outcome.SIMULATED_DISPATCH)
            check(jarvis.actionLog().size == 1)
        }
        test("memory absence is UNKNOWN and does not fail command") {
            val jarvis = MockJarvis({ true }, { null })
            check(jarvis.historicalStatus(id).result().confirmation == Confirmation.UNKNOWN)
            check(jarvis.previewHistory().result().entries.isEmpty())
            check(jarvis.execute(MockJarvis.Command.GREETING, false, false) == MockJarvis.Outcome.REPLY_READY)
        }
        test("factory and asynchronous failures are neutral") {
            val broken = FakeMemory().apply {
                history = CompletableFuture<HistorySnapshot>().apply { completeExceptionally(IllegalStateException()) }
                status = CompletableFuture<HistoricalConfirmation>().apply { completeExceptionally(IllegalStateException()) }
            }
            for (supplier in listOf<() -> MemoryContract?>({ broken }, { throw IllegalStateException() })) {
                val jarvis = MockJarvis({ true }, supplier)
                check(jarvis.previewHistory().result().entries.isEmpty())
                check(jarvis.historicalStatus(id).result().confirmation == Confirmation.UNKNOWN)
                check(jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, true) == MockJarvis.Outcome.SIMULATED_DISPATCH)
            }
        }
        test("mismatched event ID cannot claim confirmation") {
            val memory = FakeMemory().apply { status = CompletableFuture.completedFuture(confirmed().copy(eventId = UUID.randomUUID())) }
            check(MockJarvis({ true }, { memory }).historicalStatus(id).result().confirmation == Confirmation.UNKNOWN)
        }
        test("unavailable or OFF cannot smuggle a confirmed result") {
            for (state in listOf(MemoryAvailability.OFF, MemoryAvailability.UNAVAILABLE)) {
                val memory = FakeMemory().apply { status = CompletableFuture.completedFuture(confirmed().copy(availability = state)) }
                check(MockJarvis({ true }, { memory }).historicalStatus(id).result().confirmation == Confirmation.UNKNOWN)
            }
        }
        test("late memory after STOP cannot initiate or resurrect actions") {
            val memory = FakeMemory().apply { status = CompletableFuture() }
            val jarvis = MockJarvis({ true }, { memory })
            val pending = jarvis.historicalStatus(id)
            jarvis.execute(MockJarvis.Command.STOP, true, true)
            memory.status.complete(confirmed()); pending.result()
            check(jarvis.actionLog().isEmpty())
            check(jarvis.execute(MockJarvis.Command.FLASHLIGHT, true, true) == MockJarvis.Outcome.CANCELLED)
        }
        test("switching OFF suppresses queued historical data") {
            var on = true
            val memory = FakeMemory().apply { history = CompletableFuture(); status = CompletableFuture() }
            val jarvis = MockJarvis({ on }, { memory })
            val history = jarvis.previewHistory(); val status = jarvis.historicalStatus(id)
            on = false
            memory.history.complete(HistorySnapshot(MemoryAvailability.AVAILABLE,
                listOf(HistoricalEntry(id, 1, HistoricalKind.VOLUME))))
            memory.status.complete(confirmed())
            check(history.result().entries.isEmpty())
            check(status.result().confirmation == Confirmation.UNKNOWN)
        }
        test("read limit bounded and optional flag failure defaults OFF") {
            val memory = FakeMemory()
            MockJarvis({ true }, { memory }).previewHistory(Int.MAX_VALUE).result()
            check(memory.lastLimit == 128)
            val jarvis = MockJarvis({ throw IllegalStateException() }, { error("must not open") })
            check(jarvis.previewHistory().result().availability == MemoryAvailability.OFF)
        }
        println("Memory Contract Gate JVM: $passed PASS; mock Jarvis only, production/Android NOT RUN")
    }
}
