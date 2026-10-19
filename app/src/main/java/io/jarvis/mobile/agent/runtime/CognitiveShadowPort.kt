package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Neutral read-only Cognitive Core ↔ AgentRuntime boundary (Э2.4).
 *
 * Lives in src/main so AgentRuntime can call it without depending on src/lab.
 * [Observation.VerifiedSeen] is created **only** inside this port after it
 * re-samples the runtime-bound [TaskStateSource] + session/world providers.
 * Public [installTaskStateSource] always rejects; binding requires a one-shot
 * [TaskStateBindToken]. Provider / task-source install generations are pinned
 * in pre-currency so mid-flight replacement is detectable.
 */
object CognitiveShadowPort {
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

    sealed interface Gen {
        data class Available(val value: Long) : Gen {
            init { require(value >= 0L) }
        }
        data object Unavailable : Gen
    }

    /**
     * Currency sampled by the port from registered sources.
     * Provider and task-source install generations pin identity across reasoning.
     */
    data class TrustedCurrency(
        val taskId: Long,
        val requestGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val sessionGeneration: Gen,
        val worldEpoch: Gen,
        val sessionProviderGeneration: Long,
        val worldProviderGeneration: Long,
        val taskSourceGeneration: Long
    ) {
        init {
            require(taskId > 0L && requestGeneration > 0L && meaningRevision > 0L)
            require(cancellationEpoch >= 0L)
            require(sessionProviderGeneration >= 0L && worldProviderGeneration >= 0L)
            require(taskSourceGeneration >= 0L)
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
        SYNTHETIC_DIAGNOSTIC,
        DEVICE_ADAPTER_CLAIM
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
        data class Seen(
            val proposal: TypedShadowProposal,
            val claimedCurrency: TrustedCurrency,
            val provenance: Provenance
        ) : Observation {
            val androidDispatchCount: Long get() = 0L
            val verified: Boolean get() = false
        }
        /**
         * Port-sealed: [seal] must be [CognitiveShadowPort]'s private SEAL.
         * Forged construction with any other seal fails in init.
         * [factEligible] stays false for all diagnostic installs in Э2.4.
         */
        class VerifiedSeen(
            val proposal: TypedShadowProposal,
            val currency: TrustedCurrency,
            val provenance: Provenance,
            val factEligible: Boolean,
            seal: Any
        ) : Observation {
            init {
                require(seal === SEAL) { "UNTRUSTED_VERIFIED_SEEN_FORGERY" }
            }

            val androidDispatchCount: Long get() = 0L
            val authorityGranted: Boolean get() = false
            val diagnosticOnly: Boolean get() = !factEligible

            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is VerifiedSeen) return false
                return proposal == other.proposal && currency == other.currency &&
                    provenance == other.provenance && factEligible == other.factEligible
            }

            override fun hashCode(): Int =
                arrayOf(proposal, currency, provenance, factEligible).contentHashCode()

            override fun toString(): String =
                "VerifiedSeen(proposal=$proposal, currency=$currency, provenance=$provenance, factEligible=$factEligible)"
        }
    }

    private val SEAL = Any()
    private val TASK_BIND_SEAL = Any()
    private val taskSourceLock = Any()

    fun interface Adapter {
        fun observe(request: Request, stillActive: () -> Boolean): Observation
    }

    fun interface SessionGenerationProvider {
        fun currentSessionGeneration(): Long?
    }

    interface WorldEpochProvider {
        fun currentWorldEpoch(): Long?
        fun provenance(): Provenance
        /** Ignored for public diagnostic installs — always treated as non-fact. */
        fun isTrustedDeviceFact(): Boolean = false
    }

    fun interface VolumeFactsProvider {
        fun currentVolumeFacts(): Pair<Int, Int>?
    }

    /**
     * Narrow read-only task currency source. Bound once by AgentRuntime via
     * [TaskStateBindToken]; must not capture per-call shouldContinue closures.
     */
    fun interface TaskStateSource {
        data class Snapshot(
            val taskId: Long,
            val requestGeneration: Long,
            val cancellationEpoch: Long,
            val meaningRevision: Long,
            val ownerActive: Boolean
        ) {
            init {
                require(taskId > 0L && requestGeneration > 0L && meaningRevision > 0L)
                require(cancellationEpoch >= 0L)
            }
        }

        fun sample(): Snapshot?
    }

    /**
     * One-shot bind capability. Constructible only with port [TASK_BIND_SEAL]
     * via [issueTaskStateBindTokenOnce]. Public [installTaskStateSource] cannot mint.
     */
    class TaskStateBindToken(seal: Any) {
        init {
            require(seal === TASK_BIND_SEAL) { "TASK_SOURCE_BIND_TOKEN_FORGERY" }
        }
    }

    /**
     * Sealed trust capability — no public mint in Э2.4. Reserved so a future
     * trusted device binder can call [installTrustedDeviceWorldEpochProvider].
     */
    class DeviceTrustToken private constructor() {
        companion object {
            // Intentionally empty — no minting API in this stage.
        }
    }

    /** Forces synthetic / non-fact regardless of the wrapped provider's claims. */
    private class DiagnosticWorldEpochGate(
        private val inner: WorldEpochProvider
    ) : WorldEpochProvider {
        override fun currentWorldEpoch(): Long? = inner.currentWorldEpoch()
        override fun provenance(): Provenance = Provenance.SYNTHETIC_DIAGNOSTIC
        override fun isTrustedDeviceFact(): Boolean = false
    }

    @Volatile private var adapter: Adapter? = null
    @Volatile private var sessionProvider: SessionGenerationProvider? = null
    @Volatile private var worldProvider: WorldEpochProvider? = null
    @Volatile private var volumeFactsProvider: VolumeFactsProvider? = null
    @Volatile private var taskStateSource: TaskStateSource? = null
    @Volatile private var trustedDeviceWorld: WorldEpochProvider? = null
    @Volatile private var issuedTaskBindToken: TaskStateBindToken? = null

    private val sessionInstallGeneration = AtomicLong(0L)
    private val worldInstallGeneration = AtomicLong(0L)
    private val taskSourceInstallGeneration = AtomicLong(0L)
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

    /**
     * Public install is forbidden (Э2.4). Always returns false and never binds.
     * Runtime must use [issueTaskStateBindTokenOnce] + [bindTaskStateSource].
     */
    @Suppress("UNUSED_PARAMETER")
    fun installTaskStateSource(source: TaskStateSource?): Boolean = false

    /**
     * Mints the sole bind token. Second call returns null until
     * [resetProvidersForTests] clears issuance (test harness only).
     */
    fun issueTaskStateBindTokenOnce(): TaskStateBindToken? {
        synchronized(taskSourceLock) {
            if (issuedTaskBindToken != null) return null
            val token = TaskStateBindToken(TASK_BIND_SEAL)
            issuedTaskBindToken = token
            return token
        }
    }

    /**
     * Binds [source] only when [token] is the issued runtime token.
     * Re-bind with the same token bumps [taskSourceGeneration] (detectable mid-flight).
     */
    fun bindTaskStateSource(token: TaskStateBindToken, source: TaskStateSource) {
        synchronized(taskSourceLock) {
            require(token === issuedTaskBindToken) { "TASK_SOURCE_BIND_TOKEN_INVALID" }
            taskStateSource = source
            taskSourceInstallGeneration.incrementAndGet()
        }
    }

    fun hasTaskStateSource(): Boolean = taskStateSource != null

    fun taskSourceGeneration(): Long = taskSourceInstallGeneration.get()

    /**
     * Test-only replacement that bumps generation so mid-reasoning swap yields
     * [TASK_SOURCE_REPLACED]. Production code must not use this.
     */
    fun replaceTaskStateSourceForTests(source: TaskStateSource?) {
        synchronized(taskSourceLock) {
            taskStateSource = source
            taskSourceInstallGeneration.incrementAndGet()
        }
    }

    fun installSessionProvider(provider: SessionGenerationProvider?) {
        sessionProvider = provider
        sessionInstallGeneration.incrementAndGet()
    }

    /**
     * Public registration is always diagnostic: wraps the provider so
     * [isTrustedDeviceFact] cannot self-declare trust and provenance is
     * forced to [Provenance.SYNTHETIC_DIAGNOSTIC].
     */
    fun installWorldEpochProvider(provider: WorldEpochProvider?) {
        worldProvider = provider?.let { DiagnosticWorldEpochGate(it) }
        trustedDeviceWorld = null
        worldInstallGeneration.incrementAndGet()
    }

    /**
     * Reserved trusted-device path. Requires [DeviceTrustToken] (unmintable here).
     * Not used in Э2.4 — present so trust cannot be claimed via the public install.
     */
    @Suppress("UNUSED_PARAMETER")
    fun installTrustedDeviceWorldEpochProvider(
        token: DeviceTrustToken,
        provider: WorldEpochProvider
    ) {
        worldProvider = provider
        trustedDeviceWorld = provider
        worldInstallGeneration.incrementAndGet()
    }

    fun installVolumeFactsProvider(provider: VolumeFactsProvider?) {
        volumeFactsProvider = provider
    }

    fun sessionProviderGeneration(): Long = sessionInstallGeneration.get()
    fun worldProviderGeneration(): Long = worldInstallGeneration.get()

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

    /** True only when a trusted-device provider was installed via [DeviceTrustToken]. */
    fun isTrustedDeviceFactSource(): Boolean =
        trustedDeviceWorld != null &&
            worldProvider === trustedDeviceWorld &&
            worldProvider?.isTrustedDeviceFact() == true &&
            worldProvenance() == Provenance.DEVICE_ADAPTER_CLAIM

    /**
     * Port-owned sampling of full currency (task state + providers + install gens).
     * Returns null when no [TaskStateSource] is bound or it yields no snapshot.
     */
    fun sampleTrustedCurrency(): TrustedCurrency? {
        val snap = taskStateSource?.sample() ?: return null
        return TrustedCurrency(
            taskId = snap.taskId,
            requestGeneration = snap.requestGeneration,
            cancellationEpoch = snap.cancellationEpoch,
            meaningRevision = snap.meaningRevision,
            sessionGeneration = sampleSessionGeneration(),
            worldEpoch = sampleWorldEpoch(),
            sessionProviderGeneration = sessionInstallGeneration.get(),
            worldProviderGeneration = worldInstallGeneration.get(),
            taskSourceGeneration = taskSourceInstallGeneration.get()
        )
    }

    fun lastObservation(): Observation? = last.get()

    fun currencyChangeReason(pre: TrustedCurrency, post: TrustedCurrency): String? {
        if (pre.taskSourceGeneration != post.taskSourceGeneration) return "TASK_SOURCE_REPLACED"
        if (pre.worldProviderGeneration != post.worldProviderGeneration) return "PROVIDER_REPLACED"
        if (pre.sessionProviderGeneration != post.sessionProviderGeneration) {
            return "SESSION_PROVIDER_REPLACED"
        }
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

    /**
     * Runs the adapter then **port-owned** verification. The only path that can
     * produce [Observation.VerifiedSeen]. Per-call [stillActive] is independent of
     * the bound [TaskStateSource] (which must not capture call closures).
     */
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
        val finalized = when (outcome) {
            is Observation.Seen -> {
                seenCount.incrementAndGet()
                verifySeenOwned(outcome, request.currency, stillActive)
            }
            is Observation.Rejected -> {
                rejectCount.incrementAndGet()
                outcome
            }
            else -> outcome
        }
        last.set(finalized)
        return finalized
    }

    private fun reject(reason: String): Observation {
        rejectCount.incrementAndGet()
        return Observation.Rejected(reason).also { last.set(it) }
    }

    private fun verifySeenOwned(
        observation: Observation.Seen,
        preCurrency: TrustedCurrency,
        stillActive: () -> Boolean
    ): Observation {
        preCurrency.requireComplete()?.let { return reject("UNTRUSTED_$it") }
        val taskSnap = taskStateSource?.sample()
            ?: return reject("UNAVAILABLE_TASK_STATE")
        // Per-call liveness is stillActive — not a closure stored in TaskStateSource.
        if (!taskSnap.ownerActive || !stillActive()) {
            return reject("UNTRUSTED_OWNER_INACTIVE")
        }
        val post = TrustedCurrency(
            taskId = taskSnap.taskId,
            requestGeneration = taskSnap.requestGeneration,
            cancellationEpoch = taskSnap.cancellationEpoch,
            meaningRevision = taskSnap.meaningRevision,
            sessionGeneration = sampleSessionGeneration(),
            worldEpoch = sampleWorldEpoch(),
            sessionProviderGeneration = sessionInstallGeneration.get(),
            worldProviderGeneration = worldInstallGeneration.get(),
            taskSourceGeneration = taskSourceInstallGeneration.get()
        )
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
        if (observation.proposal.authorityGranted || observation.proposal.androidDispatched ||
            observation.proposal.executableCommand != null
        ) {
            return reject("UNTRUSTED_AUTHORITY_LEAK")
        }
        val resolvedProvenance = worldProvenance()
        val factEligible = isTrustedDeviceFactSource()
        val verified = Observation.VerifiedSeen(
            proposal = observation.proposal,
            currency = post,
            provenance = resolvedProvenance,
            factEligible = factEligible,
            seal = SEAL
        )
        verifiedCount.incrementAndGet()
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
        synchronized(taskSourceLock) {
            sessionProvider = null
            worldProvider = null
            volumeFactsProvider = null
            taskStateSource = null
            trustedDeviceWorld = null
            issuedTaskBindToken = null
            sessionInstallGeneration.incrementAndGet()
            worldInstallGeneration.incrementAndGet()
            taskSourceInstallGeneration.incrementAndGet()
        }
    }
}
