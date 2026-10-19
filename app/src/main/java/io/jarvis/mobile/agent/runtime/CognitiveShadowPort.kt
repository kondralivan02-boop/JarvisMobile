package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Neutral read-only Cognitive Core ↔ AgentRuntime boundary (Э2.2).
 *
 * Lives in src/main so AgentRuntime can call it without depending on src/lab.
 * Production builds never install an [Adapter]; Lab/diagnostics may install one
 * for observation only. The observation never selects a command route and never
 * reaches ActionEngine.
 *
 * [Observation.Seen] is **not** trusted until [verifySeen] re-samples currency
 * via a supplier (post-reasoning) and matches pre + claimed. Provenance for
 * VerifiedSeen comes only from the installed [WorldEpochProvider], never from
 * a caller-elevated label on the Request/Seen.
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

    /**
     * Caller-supplied provenance labels are intentionally absent: they must
     * not elevate trust. [worldProvenance] / [WorldEpochProvider] alone decide.
     */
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
        /**
         * Currency re-checked post-reasoning. [factEligible] is true only when the
         * installed [WorldEpochProvider.isTrustedDeviceFact] says so — synthetic
         * diagnostic provenance never becomes an executable device fact.
         */
        data class VerifiedSeen(
            val proposal: TypedShadowProposal,
            val currency: TrustedCurrency,
            val provenance: Provenance,
            val factEligible: Boolean
        ) : Observation {
            val androidDispatchCount: Long get() = 0L
            val authorityGranted: Boolean get() = false
            val diagnosticOnly: Boolean get() = !factEligible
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
        /** True only for a future trusted device-backed provider. Default false. */
        fun isTrustedDeviceFact(): Boolean = false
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

    fun isTrustedDeviceFactSource(): Boolean =
        worldProvider?.isTrustedDeviceFact() == true &&
            worldProvenance() == Provenance.DEVICE_ADAPTER_CLAIM

    fun lastObservation(): Observation? = last.get()

    /** Specific stale/unavailable reason when post-reasoning currency differs from pre. */
    fun currencyChangeReason(pre: TrustedCurrency, post: TrustedCurrency): String? {
        if (post.sessionGeneration is Gen.Unavailable) return "UNAVAILABLE_SESSION_GENERATION"
        if (post.worldEpoch is Gen.Unavailable) return "UNAVAILABLE_WORLD_EPOCH"
        if (pre.sessionOrNull() != post.sessionOrNull()) return "STALE_SESSION_GENERATION"
        if (pre.worldOrNull() != post.worldOrNull()) return "STALE_WORLD_EPOCH"
        if (pre.taskId != post.taskId) return "STALE_TASK_ID"
        if (pre.requestGeneration != post.requestGeneration) return "STALE_REQUEST_GENERATION"
        if (pre.cancellationEpoch != post.cancellationEpoch) return "STALE_CANCELLATION_EPOCH"
        if (pre.meaningRevision != post.meaningRevision) return "STALE_MEANING_REVISION"
        return null
    }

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
     * Re-validates an adapter [Observation.Seen].
     * [currentCurrency] is sampled **now** (post-reasoning) so a consumer cannot
     * pass a stale frozen object. Must equal [preCurrency] and [Seen.claimedCurrency].
     * Provenance on the result comes from [worldProvenance], not the Seen label.
     */
    fun verifySeen(
        observation: Observation,
        preCurrency: TrustedCurrency,
        currentCurrency: () -> TrustedCurrency,
        stillOwner: () -> Boolean
    ): Observation {
        if (observation is Observation.Disabled || observation is Observation.Skipped) {
            return observation
        }
        if (observation is Observation.Rejected) return observation
        if (observation !is Observation.Seen) {
            return Observation.Rejected("UNTRUSTED_NOT_SEEN")
        }
        fun reject(reason: String): Observation {
            rejectCount.incrementAndGet()
            return Observation.Rejected(reason).also { last.set(it) }
        }
        preCurrency.requireComplete()?.let { return reject("UNTRUSTED_$it") }
        val post = runCatching { currentCurrency() }.getOrElse {
            return reject("CURRENCY_SAMPLE_ERROR:${it::class.simpleName}")
        }
        currencyChangeReason(preCurrency, post)?.let { return reject(it) }
        if (observation.claimedCurrency != post) {
            currencyChangeReason(observation.claimedCurrency, post)?.let { return reject(it) }
            return reject("UNTRUSTED_CURRENCY_MISMATCH")
        }
        if (observation.claimedCurrency != preCurrency) {
            return reject("UNTRUSTED_CLAIMED_NE_PRE")
        }
        if (observation.proposal.shadowTaskId != post.taskId) {
            return reject("UNTRUSTED_TASK_ID")
        }
        if (observation.proposal.meaningRevision != post.meaningRevision) {
            return reject("UNTRUSTED_MEANING_REVISION")
        }
        val world = post.worldOrNull()
        if (world == null || observation.proposal.worldEpoch != world) {
            return reject("UNTRUSTED_WORLD_EPOCH")
        }
        if (!stillOwner()) {
            return reject("UNTRUSTED_OWNER_INACTIVE")
        }
        if (observation.proposal.authorityGranted || observation.proposal.androidDispatched ||
            observation.proposal.executableCommand != null
        ) {
            return reject("UNTRUSTED_AUTHORITY_LEAK")
        }
        // Provider decides provenance — caller/adapter labels cannot elevate to device fact.
        val resolvedProvenance = worldProvenance()
        val factEligible = isTrustedDeviceFactSource() &&
            resolvedProvenance == Provenance.DEVICE_ADAPTER_CLAIM
        val verified = Observation.VerifiedSeen(
            proposal = observation.proposal,
            currency = post,
            provenance = resolvedProvenance,
            factEligible = factEligible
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
