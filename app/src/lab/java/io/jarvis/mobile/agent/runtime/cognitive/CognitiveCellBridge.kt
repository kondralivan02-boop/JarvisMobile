package io.jarvis.mobile.agent.runtime.cognitive

import io.jarvis.mobile.cell07.MemoryBridgeContract
import io.jarvis.mobile.cell07.MemoryQuery
import io.jarvis.mobile.cell07.MemoryResult
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * CG/CELL research boundary. No voice, planner, cloud or Android authority calls.
 * A live caller cannot turn memory into a command or permission.
 */
object CognitiveCellBridge {
    /** Explicitly OFF for every Lab build; no user/model/memory override. */
    const val LIVE_INTEGRATION_ENABLED: Boolean = false

    sealed interface RuntimeVerdict {
        data object Disabled : RuntimeVerdict
    }

    /** Deliberately does not evaluate the provider or query any storage. */
    @Suppress("UNUSED_PARAMETER")
    fun runtimeEntry(bridgeFactory: () -> MemoryBridgeContract): RuntimeVerdict =
        RuntimeVerdict.Disabled

    private val inspectionWorker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "jarvis-cell-readonly-lab").apply { isDaemon = true }
    }

    /**
     * Lab inspection ONLY, not called from AgentRuntime or the voice service.
     * The provider is created and queried on a dedicated worker, never the UI
     * or microphone thread. ControlledMemoryBridge remains the source of
     * lifecycle/epoch validation; consumers must recheck before publication.
     */
    internal fun inspectReadOnly(
        bridgeFactory: () -> MemoryBridgeContract,
        query: MemoryQuery
    ): CompletableFuture<MemoryResult> {
        val future = CompletableFuture<MemoryResult>()
        inspectionWorker.execute {
            try {
                val bridge = bridgeFactory()
                (suspend { bridge.requestContext(query) }).startCoroutine(
                    object : Continuation<MemoryResult> {
                        override val context: CoroutineContext = EmptyCoroutineContext
                        override fun resumeWith(result: Result<MemoryResult>) {
                            // A suspended provider may resume on a different thread.
                            inspectionWorker.execute {
                                future.complete(result.getOrElse { MemoryResult.Unavailable })
                            }
                        }
                    }
                )
            } catch (_: Exception) {
                future.complete(MemoryResult.Unavailable)
            }
        }
        return future
    }
}
