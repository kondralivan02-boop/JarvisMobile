package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Neutral read-only Cognitive Core ↔ AgentRuntime boundary (Э2).
 *
 * Lives in src/main so AgentRuntime can call it without depending on src/lab.
 * Production builds never install an [Adapter]; Lab/diagnostics may install one
 * for observation only. The observation never selects a command route and never
 * reaches ActionEngine.
 *
 * Levels: (1) understanding/context (2) task currency (3) Android authority —
 * this port covers 1–2 only. Level 3 stays OwnerGate → AndroidOperationAuthority
 * → ActionEngine (unchanged).
 */
object CognitiveShadowPort {
    /** Structured volume demo hint — not free-text phrase matching. */
    data class VolumeHint(
        val downSteps: Int,
        val volumeIndex: Int,
        val volumeMax: Int,
        val worldEpoch: Long = 9L
    ) {
        init {
            require(downSteps in 1..10)
            require(volumeMax > 0 && volumeIndex in 0..volumeMax)
            require(worldEpoch > 0L)
        }
    }

    /**
     * Trusted currency from AgentRuntime / TaskContext / cancellation —
     * never a model-supplied LiveState claim.
     */
    data class TrustedCurrency(
        val taskId: Long,
        val requestGeneration: Long,
        val sessionGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val worldEpoch: Long
    ) {
        init {
            require(taskId > 0L && requestGeneration > 0L && meaningRevision > 0L && worldEpoch > 0L)
            require(sessionGeneration >= 0L && cancellationEpoch >= 0L)
        }
    }

    data class Request(
        val currency: TrustedCurrency,
        val volume: VolumeHint,
        val originUserTurn: Boolean = true
    )

    data class TypedShadowProposal(
        val capabilityId: String,
        val shadowTaskId: Long,
        val cognitiveTaskId: Long,
        val meaningRevision: Long,
        val worldEpoch: Long
    ) {
        val authorityGranted: Boolean get() = false
        val androidDispatched: Boolean get() = false
        val executableCommand: Nothing? get() = null
    }

    sealed interface Observation {
        data object Disabled : Observation
        data object Skipped : Observation
        data class Rejected(val reason: String) : Observation
        data class Seen(val proposal: TypedShadowProposal) : Observation {
            val androidDispatchCount: Long get() = 0L
        }
    }

    fun interface Adapter {
        /**
         * Read-only. Must not call ActionEngine / OwnerGate / Android APIs.
         * [stillActive] is re-sampled by the adapter before publishing Seen.
         */
        fun observe(request: Request, stillActive: () -> Boolean): Observation
    }

    @Volatile
    private var adapter: Adapter? = null
    private val last = AtomicReference<Observation?>(null)
    private val observeCount = AtomicLong(0L)
    private val rejectCount = AtomicLong(0L)
    private val errorCount = AtomicLong(0L)
    private val seenCount = AtomicLong(0L)

    fun enabled(): Boolean = adapter != null

    fun install(next: Adapter?) {
        adapter = next
        last.set(null)
    }

    fun lastObservation(): Observation? = last.get()

    fun stats(): Stats = Stats(
        observeCount.get(), seenCount.get(), rejectCount.get(), errorCount.get(), enabled()
    )

    data class Stats(
        val observes: Long,
        val seen: Long,
        val rejected: Long,
        val errors: Long,
        val enabled: Boolean
    )

    /**
     * Fail-closed observation. Exceptions become Rejected and never propagate
     * into the caller's command path.
     */
    fun observe(request: Request, stillActive: () -> Boolean): Observation {
        val current = adapter ?: return Observation.Disabled.also { last.set(it) }
        observeCount.incrementAndGet()
        val outcome = runCatching {
            if (!stillActive()) return@runCatching Observation.Rejected("INACTIVE")
            current.observe(request, stillActive)
        }.getOrElse { error ->
            errorCount.incrementAndGet()
            Observation.Rejected("ADAPTER_ERROR:${error::class.simpleName}")
        }
        when (outcome) {
            is Observation.Seen -> seenCount.incrementAndGet()
            is Observation.Rejected -> rejectCount.incrementAndGet()
            else -> Unit
        }
        last.set(outcome)
        return outcome
    }

    fun clearStatsForTests() {
        observeCount.set(0)
        seenCount.set(0)
        rejectCount.set(0)
        errorCount.set(0)
        last.set(null)
    }
}
