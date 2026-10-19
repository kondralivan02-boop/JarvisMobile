package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Neutral read-only Cognitive Core ↔ AgentRuntime boundary (Э3.1).
 *
 * Lives in src/main so AgentRuntime can call it without depending on src/lab.
 * Production task currency is read from a **private fixed** [RuntimeTaskStateSource].
 * Trusted device world/volume is a **private runtime-owned** provider, OFF by default;
 * public install paths cannot mint [DeviceTrustToken] or inject a trusted provider.
 * [Isolated] is a separate engine for JVM/lab races and cannot mutate production.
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

    fun interface Adapter {
        fun observe(request: Request, stillActive: () -> Boolean): Observation
    }

    fun interface SessionGenerationProvider {
        fun currentSessionGeneration(): Long?
    }

    interface WorldEpochProvider {
        fun currentWorldEpoch(): Long?
        fun provenance(): Provenance
        fun isTrustedDeviceFact(): Boolean = false
    }

    fun interface VolumeFactsProvider {
        fun currentVolumeFacts(): Pair<Int, Int>?
    }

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
     * Production source — private, fixed, no shouldContinue capture.
     * Not replaceable via any public API on this object.
     */
    private object RuntimeTaskStateSource : TaskStateSource {
        override fun sample(): TaskStateSource.Snapshot? {
            val liveTask = TaskContext.current() ?: return null
            val liveEpoch = liveTask.cancellationEpoch
            val ownerOk =
                io.jarvis.mobile.agent.AgentCommandCancellation.isActive(liveEpoch) &&
                    TaskContext.isFresh(liveTask)
            val liveSnap = TaskContext.currentMeaningIfFresh(liveEpoch) ?: return null
            return TaskStateSource.Snapshot(
                taskId = liveTask.taskId,
                requestGeneration = liveTask.requestGeneration,
                cancellationEpoch = liveEpoch,
                meaningRevision = liveSnap.token.revision,
                ownerActive = ownerOk
            )
        }
    }

    /**
     * Unmintable trust capability. Private constructor + empty companion: no public
     * or same-module mint path. [installTrustedDeviceWorldEpochProvider] refuses
     * regardless (Э3.1).
     */
    class DeviceTrustToken private constructor() {
        companion object {
            // Intentionally empty — no mint API.
        }
    }

    private class DiagnosticWorldEpochGate(
        private val inner: WorldEpochProvider
    ) : WorldEpochProvider {
        override fun currentWorldEpoch(): Long? = inner.currentWorldEpoch()
        override fun provenance(): Provenance = Provenance.SYNTHETIC_DIAGNOSTIC
        override fun isTrustedDeviceFact(): Boolean = false
    }

    /**
     * Shared observe/verify engine. Production uses [allowSourceMutation]=false.
     * [Isolated] uses true so race tests can exercise TASK_SOURCE_REPLACED without
     * touching the production engine.
     */
    private class Engine(
        private val fixedIdentitySource: TaskStateSource,
        private val allowSourceMutation: Boolean
    ) {
        @Volatile private var adapter: Adapter? = null
        @Volatile private var sessionProvider: SessionGenerationProvider? = null
        @Volatile private var worldProvider: WorldEpochProvider? = null
        @Volatile private var volumeFactsProvider: VolumeFactsProvider? = null
        @Volatile private var taskStateSource: TaskStateSource = fixedIdentitySource
        @Volatile private var trustedDeviceWorld: WorldEpochProvider? = null
        @Volatile private var runtimeTrustedActive = false

        private val sessionInstallGeneration = AtomicLong(0L)
        private val worldInstallGeneration = AtomicLong(0L)
        private val taskSourceInstallGeneration = AtomicLong(1L)
        private val runtimeTrustedWorldEpoch = AtomicLong(1L)
        private val runtimeTrustedVolume = AtomicReference(6 to 15)

        /** Private identity — never constructed or installed via public APIs. */
        private val runtimeOwnedTrustedWorld = object : WorldEpochProvider {
            override fun currentWorldEpoch(): Long? {
                if (!runtimeTrustedActive) return null
                val v = runtimeTrustedWorldEpoch.get()
                return if (v > 0L) v else null
            }
            override fun provenance(): Provenance = Provenance.DEVICE_ADAPTER_CLAIM
            override fun isTrustedDeviceFact(): Boolean = runtimeTrustedActive
        }

        private val runtimeOwnedTrustedVolume = VolumeFactsProvider {
            if (!runtimeTrustedActive) null else runtimeTrustedVolume.get()
        }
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
            sessionInstallGeneration.incrementAndGet()
        }

        fun installWorldEpochProvider(provider: WorldEpochProvider?) {
            // Public path is always diagnostic; demotes any prior trusted activation.
            runtimeTrustedActive = false
            worldProvider = provider?.let { DiagnosticWorldEpochGate(it) }
            trustedDeviceWorld = null
            worldInstallGeneration.incrementAndGet()
        }

        /**
         * Public trusted install is forbidden (Э3.1). Never mutates; never accepts
         * caller-supplied providers as factEligible sources.
         */
        @Suppress("UNUSED_PARAMETER")
        fun installTrustedDeviceWorldEpochProvider(
            token: DeviceTrustToken?,
            provider: WorldEpochProvider?
        ): String = "TRUSTED_DEVICE_INSTALL_FORBIDDEN"

        fun installVolumeFactsProvider(provider: VolumeFactsProvider?) {
            // Does not grant trust; trusted volume is only [runtimeOwnedTrustedVolume].
            if (runtimeTrustedActive && volumeFactsProvider === runtimeOwnedTrustedVolume) {
                // Keep trusted volume identity while trusted mode is on.
                return
            }
            volumeFactsProvider = provider
        }

        fun isRuntimeTrustedDeviceWorldActive(): Boolean =
            runtimeTrustedActive &&
                worldProvider === runtimeOwnedTrustedWorld &&
                trustedDeviceWorld === runtimeOwnedTrustedWorld

        /**
         * Activates the private runtime-owned trusted world/volume. Does not accept
         * a caller-supplied provider. OFF until called; experimental.
         */
        fun activateRuntimeOwnedTrustedWorld(): String {
            runtimeTrustedActive = true
            worldProvider = runtimeOwnedTrustedWorld
            trustedDeviceWorld = runtimeOwnedTrustedWorld
            volumeFactsProvider = runtimeOwnedTrustedVolume
            worldInstallGeneration.incrementAndGet()
            return "OK"
        }

        fun deactivateRuntimeOwnedTrustedWorld(): String {
            val wasTrusted = worldProvider === runtimeOwnedTrustedWorld
            runtimeTrustedActive = false
            trustedDeviceWorld = null
            if (wasTrusted) {
                worldProvider = null
                volumeFactsProvider = null
                worldInstallGeneration.incrementAndGet()
            }
            return "OK"
        }

        fun bumpRuntimeTrustedWorldEpoch(): String {
            if (!runtimeTrustedActive) return "TRUSTED_WORLD_INACTIVE"
            runtimeTrustedWorldEpoch.incrementAndGet()
            return "OK"
        }

        fun setRuntimeTrustedVolumeFacts(index: Int, max: Int): String {
            if (!runtimeTrustedActive) return "TRUSTED_WORLD_INACTIVE"
            if (max <= 0 || index !in 0..max) return "TRUSTED_VOLUME_INVALID"
            runtimeTrustedVolume.set(index to max)
            return "OK"
        }

        fun sessionProviderGeneration(): Long = sessionInstallGeneration.get()
        fun worldProviderGeneration(): Long = worldInstallGeneration.get()
        fun taskSourceGeneration(): Long = taskSourceInstallGeneration.get()

        /** True iff the active source is still the engine's fixed identity source. */
        fun isRuntimeTaskSourceBound(): Boolean = taskStateSource === fixedIdentitySource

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
            trustedDeviceWorld != null &&
                worldProvider === trustedDeviceWorld &&
                worldProvider?.isTrustedDeviceFact() == true &&
                worldProvenance() == Provenance.DEVICE_ADAPTER_CLAIM

        fun sampleTrustedCurrency(): TrustedCurrency? {
            val snap = taskStateSource.sample() ?: return null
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

        /**
         * Isolated-only. Production engine always returns [TASK_SOURCE_REPLACE_FORBIDDEN]
         * and never mutates.
         */
        fun replaceTaskStateSourceForTests(source: TaskStateSource?): String {
            if (!allowSourceMutation) return "TASK_SOURCE_REPLACE_FORBIDDEN"
            if (source == null) return "TASK_SOURCE_REPLACE_NULL_FORBIDDEN"
            taskStateSource = source
            taskSourceInstallGeneration.incrementAndGet()
            return "OK"
        }

        fun observe(request: Request, stillActive: () -> Boolean): Observation {
            val current = adapter ?: return Observation.Disabled.also { last.set(it) }
            if (!isRuntimeTaskSourceBound() && !allowSourceMutation) {
                // Production must never run with a non-identity source.
                rejectCount.incrementAndGet()
                return Observation.Rejected("TASK_SOURCE_NOT_RUNTIME_BOUND").also { last.set(it) }
            }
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
            if (!allowSourceMutation && !isRuntimeTaskSourceBound()) {
                return reject("TASK_SOURCE_NOT_RUNTIME_BOUND")
            }
            val taskSnap = taskStateSource.sample()
                ?: return reject("UNAVAILABLE_TASK_STATE")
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

        /**
         * Clears session/world/volume providers only.
         * Never clears or replaces the fixed task-source identity; never mints tokens.
         */
        fun resetProvidersForTests() {
            sessionProvider = null
            worldProvider = null
            volumeFactsProvider = null
            trustedDeviceWorld = null
            runtimeTrustedActive = false
            sessionInstallGeneration.incrementAndGet()
            worldInstallGeneration.incrementAndGet()
            // taskStateSource + taskSourceInstallGeneration intentionally untouched
            // on production; Isolated may still hold a replaced source until
            // restoreRuntimeTaskStateSourceForTests().
        }

        fun restoreRuntimeTaskStateSourceForTests() {
            if (!allowSourceMutation) return
            taskStateSource = fixedIdentitySource
            taskSourceInstallGeneration.incrementAndGet()
        }
    }

    data class Stats(
        val observes: Long,
        val seen: Long,
        val verified: Long,
        val rejected: Long,
        val errors: Long,
        val enabled: Boolean
    )

    private val production = Engine(
        fixedIdentitySource = RuntimeTaskStateSource,
        allowSourceMutation = false
    )

    /**
     * Separate engine for JVM/lab probes. Mutating it cannot change [production].
     * Visibility: public nested class — any same-module caller can construct via
     * [isolatedForTests]; that is intentional isolation, not a trust boundary.
     */
    class Isolated private constructor(private val engine: Engine) {
        fun enabled(): Boolean = engine.enabled()
        fun install(next: Adapter?) = engine.install(next)
        fun installSessionProvider(provider: SessionGenerationProvider?) =
            engine.installSessionProvider(provider)
        fun installWorldEpochProvider(provider: WorldEpochProvider?) =
            engine.installWorldEpochProvider(provider)
        fun installVolumeFactsProvider(provider: VolumeFactsProvider?) =
            engine.installVolumeFactsProvider(provider)
        fun sampleTrustedCurrency(): TrustedCurrency? = engine.sampleTrustedCurrency()
        fun sampleVolumeFacts(): Pair<Int, Int>? = engine.sampleVolumeFacts()
        fun taskSourceGeneration(): Long = engine.taskSourceGeneration()
        fun isRuntimeTaskSourceBound(): Boolean = engine.isRuntimeTaskSourceBound()
        fun replaceTaskStateSourceForTests(source: TaskStateSource?): String =
            engine.replaceTaskStateSourceForTests(source)
        fun restoreRuntimeTaskStateSourceForTests() = engine.restoreRuntimeTaskStateSourceForTests()
        fun activateRuntimeOwnedTrustedWorld(): String =
            engine.activateRuntimeOwnedTrustedWorld()
        fun deactivateRuntimeOwnedTrustedWorld(): String =
            engine.deactivateRuntimeOwnedTrustedWorld()
        fun isRuntimeTrustedDeviceWorldActive(): Boolean =
            engine.isRuntimeTrustedDeviceWorldActive()
        fun bumpRuntimeTrustedWorldEpoch(): String = engine.bumpRuntimeTrustedWorldEpoch()
        fun setRuntimeTrustedVolumeFacts(index: Int, max: Int): String =
            engine.setRuntimeTrustedVolumeFacts(index, max)
        fun isTrustedDeviceFactSource(): Boolean = engine.isTrustedDeviceFactSource()
        fun observe(request: Request, stillActive: () -> Boolean): Observation =
            engine.observe(request, stillActive)
        fun clearStatsForTests() = engine.clearStatsForTests()
        fun resetProvidersForTests() = engine.resetProvidersForTests()
        fun stats(): Stats = engine.stats()
        fun worldProviderGeneration(): Long = engine.worldProviderGeneration()

        companion object {
            fun forTests(): Isolated = Isolated(
                Engine(
                    fixedIdentitySource = RuntimeTaskStateSource,
                    allowSourceMutation = true
                )
            )
        }
    }

    fun isolatedForTests(): Isolated = Isolated.forTests()

    /**
     * Experimental enablement of the **private** runtime-owned trusted device world.
     * OFF by default. Does not accept a caller-supplied provider (cannot inject trust).
     * Public visibility is not a trust boundary — enabling only activates the private
     * sampler; [installTrustedDeviceWorldEpochProvider] remains forbidden.
     */
    object RuntimeTrustedDeviceAccess {
        fun enable(): String = production.activateRuntimeOwnedTrustedWorld()
        fun disable(): String = production.deactivateRuntimeOwnedTrustedWorld()
        fun isActive(): Boolean = production.isRuntimeTrustedDeviceWorldActive()
        fun bumpWorldEpoch(): String = production.bumpRuntimeTrustedWorldEpoch()
        fun setVolumeFacts(index: Int, max: Int): String =
            production.setRuntimeTrustedVolumeFacts(index, max)
    }

    // --- Production façade (AgentRuntime uses only these) ---

    fun enabled(): Boolean = production.enabled()
    fun install(next: Adapter?) = production.install(next)
    fun installSessionProvider(provider: SessionGenerationProvider?) =
        production.installSessionProvider(provider)
    fun installWorldEpochProvider(provider: WorldEpochProvider?) =
        production.installWorldEpochProvider(provider)
    @Suppress("UNUSED_PARAMETER")
    fun installTrustedDeviceWorldEpochProvider(
        token: DeviceTrustToken?,
        provider: WorldEpochProvider?
    ): String = production.installTrustedDeviceWorldEpochProvider(token, provider)
    fun installVolumeFactsProvider(provider: VolumeFactsProvider?) =
        production.installVolumeFactsProvider(provider)
    fun sessionProviderGeneration(): Long = production.sessionProviderGeneration()
    fun worldProviderGeneration(): Long = production.worldProviderGeneration()
    fun taskSourceGeneration(): Long = production.taskSourceGeneration()
    fun sampleSessionGeneration(): Gen = production.sampleSessionGeneration()
    fun sampleWorldEpoch(): Gen = production.sampleWorldEpoch()
    fun sampleVolumeFacts(): Pair<Int, Int>? = production.sampleVolumeFacts()
    fun worldProvenance(): Provenance = production.worldProvenance()
    fun isTrustedDeviceFactSource(): Boolean = production.isTrustedDeviceFactSource()
    fun sampleTrustedCurrency(): TrustedCurrency? = production.sampleTrustedCurrency()
    fun lastObservation(): Observation? = production.lastObservation()
    fun currencyChangeReason(pre: TrustedCurrency, post: TrustedCurrency): String? =
        production.currencyChangeReason(pre, post)
    fun stats(): Stats = production.stats()
    fun observe(request: Request, stillActive: () -> Boolean): Observation =
        production.observe(request, stillActive)
    fun clearStatsForTests() = production.clearStatsForTests()
    fun resetProvidersForTests() = production.resetProvidersForTests()

    /** Always true on production: source is the private fixed [RuntimeTaskStateSource]. */
    fun isRuntimeTaskSourceBound(): Boolean = production.isRuntimeTaskSourceBound()

    /**
     * Public install always rejected — no mutable production binding (Э2.5 D1/D3).
     */
    @Suppress("UNUSED_PARAMETER")
    fun installTaskStateSource(source: TaskStateSource?): Boolean = false

    /**
     * Public production replace always forbidden. Does not mutate. Returns reason code.
     */
    @Suppress("UNUSED_PARAMETER")
    fun replaceTaskStateSourceForTests(source: TaskStateSource?): String =
        "TASK_SOURCE_REPLACE_FORBIDDEN"

    /**
     * Token mint removed (Э2.5 D2/D3). Always null — first-caller capture impossible.
     */
    fun issueTaskStateBindTokenOnce(): Any? = null

    /**
     * Bind removed. Always returns forbidden reason; no mutation.
     */
    @Suppress("UNUSED_PARAMETER")
    fun bindTaskStateSource(token: Any?, source: TaskStateSource?): String =
        "TASK_SOURCE_BIND_FORBIDDEN"

    /** @deprecated identity always runtime-owned on production; kept for call-site clarity. */
    fun hasTaskStateSource(): Boolean = true
}
