package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Neutral read-only Cognitive Core ↔ AgentRuntime boundary (Э2.1).
 *
 * Lives in src/main so AgentRuntime can call it without depending on src/lab.
 * Production builds never install an [Adapter]; Lab/diagnostics may install one
 * for observation only. The observation never selects a command route and never
 * reaches ActionEngine.
 *
 * [Observation.Seen] from an adapter is **not** trusted until [verifySeen]
 * re-checks currency against the caller's trusted runtime snapshot.
 */
object CognitiveShadowPort {
    /** Structured volume fields already present on TaskContext.Meaning — not phrase parsing. */
    data class VolumeHint(
        val downSteps: Int,
        val volumeIndex: Int,
        val volumeMax: Int
    ) {
        init {
            require(downSteps in 1..10)
            require(volumeMax > 0 && volumeIndex in 0..volumeMax)
        }
    }

    /**
     * Optional generation that must come from an installed trusted provider.
     * [Unavailable] is not a default constant — observe rejects before the adapter.
     */
    sealed interface Gen {
        data class Available(val value: Long) : Gen {
            init { require(value >= 0L) }
        }
        data object Unavailable : Gen
    }

    /**
     * Trusted currency sampled from TaskContext + AgentCommandCancellation +
     * optional installed [SessionGenerationProvider] / [WorldEpochProvider].
     * Never a model-supplied LiveState claim.
     */
    data class TrustedCurrency(
        val taskId: Long,
        val requestGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val sessionGeneration: Gen,
        val worldEpoch: Gen
    ) {
        init {
            require(taskId > 0L && requestGeneration > 0L && meaningRevision > 0L)
            require(cancellationEpoch >= 0L)
        }

        fun sessionOrNull(): Long? =
            (sessionGeneration as? Gen.Available)?.value

        fun worldOrNull(): Long? =
            (worldEpoch as? Gen.Available)?.value

        fun requireComplete(): String? {
            if (sessionGeneration is Gen.Unavailable) return "UNAVAILABLE_SESSION_GENERATION"
            if (worldEpoch is Gen.Unavailable) return "UNAVAILABLE_WORLD_EPOCH"
            val s = (sessionGeneration as Gen.Available).value
            val w = (worldEpoch as Gen.Available).value
            if (w <= 0L) return "INVALID_WORLD_EPOCH"
            if (s < 0L) return "INVALID_SESSION_GENERATION"
            return null
        }
    }

    enum class Provenance {
        /** Adapter-built world; never a device attestation. */
        SYNTHETIC_DIAGNOSTIC,
        /** Claimed device label — still not OwnerGate authority. */
        DEVICE_ADAPTER_CLAIM
    }

    data class Request(
        val currency: TrustedCurrency,
        val volume: VolumeHint,
        val originUserTurn: Boolean = true,
        val expectedProvenance: Provenance = Provenance.SYNTHETIC_DIAGNOSTIC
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
        /**
         * Adapter claim only. Consumers must call [verifySeen] before treating
         * this as a trusted typed proposal.
         */
        data class Seen(
            val proposal: TypedShadowProposal,
            val claimedCurrency: TrustedCurrency,
            val provenance: Provenance
        ) : Observation {
            val androidDispatchCount: Long get() = 0L
            val verified: Boolean get() = false
        }
        /** Currency re-checked by the port/consumer against trusted runtime. */
        data class VerifiedSeen(
            val proposal: TypedShadowProposal,
            val currency: TrustedCurrency,
            val provenance: Provenance
        ) : Observation {
            val androidDispatchCount: Long get() = 0L
            val authorityGranted: Boolean get() = false
        }
    }

    fun interface Adapter {
        fun observe(request: Request, stillActive: () -> Boolean): Observation
    }

    /** Lab/diagnostics may install; production leaves null → UNAVAILABLE. */
    fun interface SessionGenerationProvider {
        fun currentSessionGeneration(): Long?
    }

    interface WorldEpochProvider {
        fun currentWorldEpoch(): Long?
        fun provenance(): Provenance
    }

    /**
     * Optional synthetic/diagnostic volume index+max. Never a real AudioManager
     * read unless a future trusted device adapter is explicitly installed.
     */
    fun interface VolumeFactsProvider {
        /** @return pair(index, max) or null if unavailable */
        fun currentVolumeFacts(): Pair<Int, Int>?
    }

    @Volatile private var adapter: Adapter? = null
    @Volatile private var sessionProvider: SessionGenerationProvider? = null
    @Volatile private var worldProvider: WorldEpochProvider? = null
    @Volatile private var volumeFactsProvider: VolumeFactsProvider? = null
    private val last = AtomicReference<Observation?>(null)
    private val observeCount = AtomicLong(0L)
    private val rejectCount = AtomicLong(0L)
    private val errorCount = AtomicLong(0L)
    private val seenCount = AtomicLong(0L)
    private val verifiedCount = AtomicLong(0L)

    fun enabled(): Boolean = adapter != null

    fun install(next: Adapter?) {
        adapter = next
        last.set(null)
    }

    fun installSessionProvider(provider: SessionGenerationProvider?) {
        sessionProvider = provider
    }

    fun installWorldEpochProvider(provider: WorldEpochProvider?) {
        worldProvider = provider
    }

    fun installVolumeFactsProvider(provider: VolumeFactsProvider?) {
        volumeFactsProvider = provider
    }

    fun sampleSessionGeneration(): Gen {
        val v = sessionProvider?.currentSessionGeneration() ?: return Gen.Unavailable
        return Gen.Available(v)
    }

    fun sampleWorldEpoch(): Gen {
        val v = worldProvider?.currentWorldEpoch() ?: return Gen.Unavailable
        if (v <= 0L) return Gen.Unavailable
        return Gen.Available(v)
    }

    fun sampleVolumeFacts(): Pair<Int, Int>? = volumeFactsProvider?.currentVolumeFacts()

    fun worldProvenance(): Provenance =
        worldProvider?.provenance() ?: Provenance.SYNTHETIC_DIAGNOSTIC

    fun lastObservation(): Observation? = last.get()

    fun stats(): Stats = Stats(
        observeCount.get(), seenCount.get(), verifiedCount.get(),
        rejectCount.get(), errorCount.get(), enabled()
    )

    data class Stats(
        val observes: Long,
        val seen: Long,
        val verified: Long,
        val rejected: Long,
        val errors: Long,
        val enabled: Boolean
    )

    fun observe(request: Request, stillActive: () -> Boolean): Observation {
        val current = adapter ?: return Observation.Disabled.also { last.set(it) }
        request.currency.requireComplete()?.let { reason ->
            rejectCount.incrementAndGet()
            return Observation.Rejected(reason).also { last.set(it) }
        }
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

    /**
     * Re-validates an adapter [Observation.Seen] against the trusted currency
     * the runtime sampled. Mismatch or inactive owner → Rejected(UNTRUSTED_*).
     */
    fun verifySeen(
        observation: Observation,
        expected: TrustedCurrency,
        stillOwner: () -> Boolean
    ): Observation {
        if (observation is Observation.Disabled || observation is Observation.Skipped) {
            return observation
        }
        if (observation is Observation.Rejected) return observation
        if (observation !is Observation.Seen) {
            return Observation.Rejected("UNTRUSTED_NOT_SEEN")
        }
        expected.requireComplete()?.let {
            return Observation.Rejected("UNTRUSTED_$it").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        if (observation.claimedCurrency != expected) {
            return Observation.Rejected("UNTRUSTED_CURRENCY_MISMATCH").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        if (observation.proposal.shadowTaskId != expected.taskId) {
            return Observation.Rejected("UNTRUSTED_TASK_ID").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        if (observation.proposal.meaningRevision != expected.meaningRevision) {
            return Observation.Rejected("UNTRUSTED_MEANING_REVISION").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        val world = expected.worldOrNull()
        if (world == null || observation.proposal.worldEpoch != world) {
            return Observation.Rejected("UNTRUSTED_WORLD_EPOCH").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        if (!stillOwner()) {
            return Observation.Rejected("UNTRUSTED_OWNER_INACTIVE").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        if (observation.proposal.authorityGranted || observation.proposal.androidDispatched ||
            observation.proposal.executableCommand != null
        ) {
            return Observation.Rejected("UNTRUSTED_AUTHORITY_LEAK").also { r ->
                rejectCount.incrementAndGet()
                last.set(r)
            }
        }
        val verified = Observation.VerifiedSeen(
            proposal = observation.proposal,
            currency = expected,
            provenance = observation.provenance
        )
        verifiedCount.incrementAndGet()
        last.set(verified)
        return verified
    }

    fun clearStatsForTests() {
        observeCount.set(0)
        seenCount.set(0)
        verifiedCount.set(0)
        rejectCount.set(0)
        errorCount.set(0)
        last.set(null)
    }

    fun resetProvidersForTests() {
        sessionProvider = null
        worldProvider = null
        volumeFactsProvider = null
    }
}
