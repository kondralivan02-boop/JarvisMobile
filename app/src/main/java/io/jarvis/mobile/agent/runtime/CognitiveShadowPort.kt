package io.jarvis.mobile.agent.runtime

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Neutral read-only Cognitive Core ↔ AgentRuntime boundary (Э3.1b).
 *
 * Lives in src/main so AgentRuntime can call it without depending on src/lab.
 * Production task currency is read from a **private fixed** [RuntimeTaskStateSource].
 * Trusted Android path remains **CLOSED (HOLD)**: [factEligible] stays false even when
 * a private read-only [PlatformVolumeReader] is bound. Public installs cannot mint
 * [DeviceTrustToken] or elevate trust. Volume index/max + volumeSourceGeneration enter
 * the currency snapshot; provider/sampler replace bumps that generation.
 * Provider mutation + currency sample (including ownerActive) share one lock.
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
        val taskSourceGeneration: Long,
        val volumeIndex: Int? = null,
        val volumeMax: Int? = null,
        val volumeSourceGeneration: Long = 0L
    ) {
        init {
            require(taskId > 0L && requestGeneration > 0L && meaningRevision > 0L)
            require(cancellationEpoch >= 0L)
            require(sessionProviderGeneration >= 0L && worldProviderGeneration >= 0L)
            require(taskSourceGeneration >= 0L)
            require(volumeSourceGeneration >= 0L)
            if (volumeIndex != null || volumeMax != null) {
                require(volumeMax != null && volumeMax > 0)
                require(volumeIndex != null && volumeIndex in 0..volumeMax)
            }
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

    /** Atomic currency + ownerActive pair from one [providerGate] sample. */
    data class CurrencySample(
        val currency: TrustedCurrency,
        val ownerActive: Boolean
    )

    enum class Provenance {
        SYNTHETIC_DIAGNOSTIC,
        DEVICE_ADAPTER_CLAIM
    }

    data class Request(
        val currency: TrustedCurrency,
        val volume: VolumeHint,
        val originUserTurn: Boolean = true,
        /** Caller-supplied volume numbers are always synthetic — never factEligible. */
        val callerSuppliedVolumeHint: Boolean = false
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

    /**
     * Read-only platform volume (e.g. AudioManager STREAM_MUSIC). Binding via
     * [RuntimePlatformVolumeBind] does **not** open factEligible (HOLD).
     * Prefer over [VolumeFactsProvider] when present. No Android imports here.
     */
    fun interface PlatformVolumeReader {
        fun readMusicVolume(): Pair<Int, Int>?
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
        private val providerGate = Any()

        @Volatile private var adapter: Adapter? = null
        @Volatile private var sessionProvider: SessionGenerationProvider? = null
        @Volatile private var worldProvider: WorldEpochProvider? = null
        @Volatile private var volumeFactsProvider: VolumeFactsProvider? = null
        /** Private platform reader — not a public install façade; never elevates trust. */
        @Volatile private var platformVolumeReader: PlatformVolumeReader? = null
        @Volatile private var taskStateSource: TaskStateSource = fixedIdentitySource
        /** Trusted device world remains unset (HOLD). */
        @Volatile private var trustedDeviceWorld: WorldEpochProvider? = null
        /** Isolated-only mid-sample race hooks (null on production). */
        @Volatile private var sampleRaceEntered: java.util.concurrent.CountDownLatch? = null
        @Volatile private var sampleRaceContinue: java.util.concurrent.CountDownLatch? = null

        private val sessionInstallGeneration = AtomicLong(0L)
        private val worldInstallGeneration = AtomicLong(0L)
        private val taskSourceInstallGeneration = AtomicLong(1L)
        private val volumeSourceInstallGeneration = AtomicLong(0L)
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
            synchronized(providerGate) {
                sessionProvider = provider
                sessionInstallGeneration.incrementAndGet()
            }
        }

        fun installWorldEpochProvider(provider: WorldEpochProvider?) {
            synchronized(providerGate) {
                // Public path is always diagnostic. Never installs a trusted identity.
                worldProvider = provider?.let { DiagnosticWorldEpochGate(it) }
                trustedDeviceWorld = null
                worldInstallGeneration.incrementAndGet()
            }
        }

        /**
         * Public trusted install is forbidden. Never mutates.
         */
        @Suppress("UNUSED_PARAMETER")
        fun installTrustedDeviceWorldEpochProvider(
            token: DeviceTrustToken?,
            provider: WorldEpochProvider?
        ): String = "TRUSTED_DEVICE_INSTALL_FORBIDDEN"

        fun installVolumeFactsProvider(provider: VolumeFactsProvider?) {
            synchronized(providerGate) {
                volumeFactsProvider = provider
                volumeSourceInstallGeneration.incrementAndGet()
            }
        }

        /**
         * Attach/detach private platform volume reader. Does not open factEligible.
         * Not exposed on the production install façade used by diagnostics.
         */
        fun attachPlatformVolumeReader(reader: PlatformVolumeReader?) {
            synchronized(providerGate) {
                platformVolumeReader = reader
                volumeSourceInstallGeneration.incrementAndGet()
            }
        }

        fun setSampleRaceHooksForTests(
            entered: java.util.concurrent.CountDownLatch?,
            cont: java.util.concurrent.CountDownLatch?
        ) {
            if (!allowSourceMutation) return
            sampleRaceEntered = entered
            sampleRaceContinue = cont
        }

        /** Always false — trusted Android path CLOSED (HOLD) even with platform reader. */
        fun isRuntimeTrustedDeviceWorldActive(): Boolean = false

        fun activateRuntimeOwnedTrustedWorld(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        fun deactivateRuntimeOwnedTrustedWorld(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        fun bumpRuntimeTrustedWorldEpoch(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        @Suppress("UNUSED_PARAMETER")
        fun setRuntimeTrustedVolumeFacts(index: Int, max: Int): String = "TRUSTED_DEVICE_PATH_CLOSED"

        fun sessionProviderGeneration(): Long = sessionInstallGeneration.get()
        fun worldProviderGeneration(): Long = worldInstallGeneration.get()
        fun taskSourceGeneration(): Long = taskSourceInstallGeneration.get()
        fun volumeSourceGeneration(): Long = volumeSourceInstallGeneration.get()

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

        /** Prefer platform reader; JVM diagnostic provider is fallback only. */
        fun sampleVolumeFacts(): Pair<Int, Int>? {
            platformVolumeReader?.readMusicVolume()?.let { return it }
            return volumeFactsProvider?.currentVolumeFacts()
        }

        fun worldProvenance(): Provenance =
            worldProvider?.provenance() ?: Provenance.SYNTHETIC_DIAGNOSTIC

        fun isTrustedDeviceFactSource(): Boolean = false

        private fun sampleVolumeFactsLocked(): Pair<Int, Int>? {
            platformVolumeReader?.readMusicVolume()?.let { return it }
            return volumeFactsProvider?.currentVolumeFacts()
        }

        private fun buildCurrencyFromSnap(snap: TaskStateSource.Snapshot): TrustedCurrency {
            val vol = sampleVolumeFactsLocked()
            return TrustedCurrency(
                taskId = snap.taskId,
                requestGeneration = snap.requestGeneration,
                cancellationEpoch = snap.cancellationEpoch,
                meaningRevision = snap.meaningRevision,
                sessionGeneration = sampleSessionGeneration(),
                worldEpoch = sampleWorldEpoch(),
                sessionProviderGeneration = sessionInstallGeneration.get(),
                worldProviderGeneration = worldInstallGeneration.get(),
                taskSourceGeneration = taskSourceInstallGeneration.get(),
                volumeIndex = vol?.first,
                volumeMax = vol?.second,
                volumeSourceGeneration = volumeSourceInstallGeneration.get()
            )
        }

        /**
         * Atomically samples task + session/world/volume + install generations +
         * ownerActive under [providerGate]. Isolated may insert a mid-sample race
         * window (release gate between snap and final build) when hooks are set.
         */
        fun sampleTrustedCurrencySample(): CurrencySample? {
            val entered = if (allowSourceMutation) sampleRaceEntered else null
            val cont = if (allowSourceMutation) sampleRaceContinue else null
            if (entered != null && cont != null) {
                synchronized(providerGate) {
                    // Prove the sample path was entered; then release the gate so a
                    // concurrent volume-source mutate can win the race window.
                    if (taskStateSource.sample() == null) return null
                    entered.countDown()
                }
                cont.await(3, java.util.concurrent.TimeUnit.SECONDS)
                return synchronized(providerGate) {
                    val fresh = taskStateSource.sample() ?: return null
                    CurrencySample(buildCurrencyFromSnap(fresh), fresh.ownerActive)
                }
            }
            return synchronized(providerGate) {
                val snap = taskStateSource.sample() ?: return null
                CurrencySample(buildCurrencyFromSnap(snap), snap.ownerActive)
            }
        }

        fun sampleTrustedCurrency(): TrustedCurrency? = sampleTrustedCurrencySample()?.currency

        fun lastObservation(): Observation? = last.get()

        /**
         * Equality for verify: when [ignoreVolume], volume fields are excluded so a
         * caller-supplied hint cannot be rejected solely because device volume moved.
         */
        fun currencyMatches(
            a: TrustedCurrency,
            b: TrustedCurrency,
            ignoreVolume: Boolean
        ): Boolean {
            if (!ignoreVolume) return a == b
            return a.copy(
                volumeIndex = b.volumeIndex,
                volumeMax = b.volumeMax,
                volumeSourceGeneration = b.volumeSourceGeneration
            ) == b
        }

        /**
         * @param ignoreVolume when true ([Request.callerSuppliedVolumeHint]), volume
         * index/max/source-generation are not part of the currency decision — caller
         * numbers never claim device volume currency.
         */
        fun currencyChangeReason(
            pre: TrustedCurrency,
            post: TrustedCurrency,
            ignoreVolume: Boolean = false
        ): String? {
            if (pre.taskSourceGeneration != post.taskSourceGeneration) return "TASK_SOURCE_REPLACED"
            if (pre.worldProviderGeneration != post.worldProviderGeneration) return "PROVIDER_REPLACED"
            if (pre.sessionProviderGeneration != post.sessionProviderGeneration) {
                return "SESSION_PROVIDER_REPLACED"
            }
            if (!ignoreVolume) {
                if (pre.volumeSourceGeneration != post.volumeSourceGeneration) {
                    return "VOLUME_SOURCE_REPLACED"
                }
            }
            if (post.sessionGeneration is Gen.Unavailable) return "UNAVAILABLE_SESSION_GENERATION"
            if (post.worldEpoch is Gen.Unavailable) return "UNAVAILABLE_WORLD_EPOCH"
            if (pre.sessionOrNull() != post.sessionOrNull()) return "STALE_SESSION_GENERATION"
            if (pre.worldOrNull() != post.worldOrNull()) return "STALE_WORLD_EPOCH"
            if (!ignoreVolume) {
                if (pre.volumeIndex != post.volumeIndex || pre.volumeMax != post.volumeMax) {
                    return "STALE_VOLUME"
                }
            }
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
            synchronized(providerGate) {
                taskStateSource = source
                taskSourceInstallGeneration.incrementAndGet()
            }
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
                    verifySeenOwned(outcome, request, stillActive)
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
            request: Request,
            stillActive: () -> Boolean
        ): Observation {
            val preCurrency = request.currency
            preCurrency.requireComplete()?.let { return reject("UNTRUSTED_$it") }
            if (!allowSourceMutation && !isRuntimeTaskSourceBound()) {
                return reject("TASK_SOURCE_NOT_RUNTIME_BOUND")
            }
            // One atomic sample: post-currency + ownerActive (no second sample()).
            val postSample = sampleTrustedCurrencySample()
                ?: return reject("UNAVAILABLE_TASK_STATE")
            val post = postSample.currency
            if (!postSample.ownerActive || !stillActive()) {
                return reject("UNTRUSTED_OWNER_INACTIVE")
            }
            val ignoreVolume = request.callerSuppliedVolumeHint
            currencyChangeReason(preCurrency, post, ignoreVolume = ignoreVolume)?.let {
                return reject(it)
            }
            if (!currencyMatches(observation.claimedCurrency, post, ignoreVolume)) {
                currencyChangeReason(
                    observation.claimedCurrency, post, ignoreVolume = ignoreVolume
                )?.let { return reject(it) }
                return reject("UNTRUSTED_CURRENCY_MISMATCH")
            }
            if (!currencyMatches(observation.claimedCurrency, preCurrency, ignoreVolume)) {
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
            // Trusted Android path CLOSED (HOLD). JVM / caller / diagnostic volume
            // never becomes factEligible. callerSuppliedVolumeHint already drove
            // ignoreVolume above (non-tautological branch).
            val factEligible = false
            val resolvedProvenance = Provenance.SYNTHETIC_DIAGNOSTIC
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
            synchronized(providerGate) {
                sessionProvider = null
                worldProvider = null
                volumeFactsProvider = null
                platformVolumeReader = null
                trustedDeviceWorld = null
                sampleRaceEntered = null
                sampleRaceContinue = null
                sessionInstallGeneration.incrementAndGet()
                worldInstallGeneration.incrementAndGet()
                volumeSourceInstallGeneration.incrementAndGet()
            }
            // taskStateSource + taskSourceInstallGeneration intentionally untouched
            // on production; Isolated may still hold a replaced source until
            // restoreRuntimeTaskStateSourceForTests().
        }

        fun restoreRuntimeTaskStateSourceForTests() {
            if (!allowSourceMutation) return
            synchronized(providerGate) {
                taskStateSource = fixedIdentitySource
                taskSourceInstallGeneration.incrementAndGet()
            }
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
        fun attachPlatformVolumeReader(reader: PlatformVolumeReader?) =
            engine.attachPlatformVolumeReader(reader)
        fun setSampleRaceHooksForTests(
            entered: java.util.concurrent.CountDownLatch?,
            cont: java.util.concurrent.CountDownLatch?
        ) = engine.setSampleRaceHooksForTests(entered, cont)
        fun sampleTrustedCurrency(): TrustedCurrency? = engine.sampleTrustedCurrency()
        fun sampleTrustedCurrencySample(): CurrencySample? = engine.sampleTrustedCurrencySample()
        fun sampleVolumeFacts(): Pair<Int, Int>? = engine.sampleVolumeFacts()
        fun taskSourceGeneration(): Long = engine.taskSourceGeneration()
        fun volumeSourceGeneration(): Long = engine.volumeSourceGeneration()
        fun isRuntimeTaskSourceBound(): Boolean = engine.isRuntimeTaskSourceBound()
        fun replaceTaskStateSourceForTests(source: TaskStateSource?): String =
            engine.replaceTaskStateSourceForTests(source)
        fun restoreRuntimeTaskStateSourceForTests() = engine.restoreRuntimeTaskStateSourceForTests()
        /** Isolated cannot open the closed trusted Android path (HOLD). */
        fun activateRuntimeOwnedTrustedWorld(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        fun deactivateRuntimeOwnedTrustedWorld(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        fun isRuntimeTrustedDeviceWorldActive(): Boolean = false
        fun bumpRuntimeTrustedWorldEpoch(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        @Suppress("UNUSED_PARAMETER")
        fun setRuntimeTrustedVolumeFacts(index: Int, max: Int): String =
            "TRUSTED_DEVICE_PATH_CLOSED"
        fun isTrustedDeviceFactSource(): Boolean = false
        fun observe(request: Request, stillActive: () -> Boolean): Observation =
            engine.observe(request, stillActive)
        fun clearStatsForTests() = engine.clearStatsForTests()
        fun resetProvidersForTests() = engine.resetProvidersForTests()
        fun stats(): Stats = engine.stats()
        fun worldProviderGeneration(): Long = engine.worldProviderGeneration()
        fun currencyChangeReason(
            pre: TrustedCurrency,
            post: TrustedCurrency,
            ignoreVolume: Boolean = false
        ): String? = engine.currencyChangeReason(pre, post, ignoreVolume)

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
     * Former public trusted-enable surface (Э3.1 FAIL). All methods refuse — the
     * trusted Android path stays CLOSED (HOLD) even when a private platform
     * volume reader is bound. Kept as explicit denial stubs.
     */
    object RuntimeTrustedDeviceAccess {
        fun enable(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        fun disable(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        fun isActive(): Boolean = false
        fun bumpWorldEpoch(): String = "TRUSTED_DEVICE_PATH_CLOSED"
        @Suppress("UNUSED_PARAMETER")
        fun setVolumeFacts(index: Int, max: Int): String = "TRUSTED_DEVICE_PATH_CLOSED"
    }

    /**
     * Sole attach point for a private [PlatformVolumeReader] (Android sampler).
     * Not a diagnostic volume-facts install and not a trust elevation:
     * always returns a CLOSED-trust acknowledgement. No public volume setters.
     */
    object RuntimePlatformVolumeBind {
        fun attach(reader: PlatformVolumeReader?): String {
            production.attachPlatformVolumeReader(reader)
            return "PLATFORM_VOLUME_BOUND_TRUST_CLOSED"
        }

        fun detach(): String {
            production.attachPlatformVolumeReader(null)
            return "PLATFORM_VOLUME_DETACHED_TRUST_CLOSED"
        }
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
    fun volumeSourceGeneration(): Long = production.volumeSourceGeneration()
    fun sampleSessionGeneration(): Gen = production.sampleSessionGeneration()
    fun sampleWorldEpoch(): Gen = production.sampleWorldEpoch()
    fun sampleVolumeFacts(): Pair<Int, Int>? = production.sampleVolumeFacts()
    fun worldProvenance(): Provenance = production.worldProvenance()
    fun isTrustedDeviceFactSource(): Boolean = production.isTrustedDeviceFactSource()
    fun sampleTrustedCurrency(): TrustedCurrency? = production.sampleTrustedCurrency()
    fun sampleTrustedCurrencySample(): CurrencySample? = production.sampleTrustedCurrencySample()
    fun lastObservation(): Observation? = production.lastObservation()
    fun currencyChangeReason(
        pre: TrustedCurrency,
        post: TrustedCurrency,
        ignoreVolume: Boolean = false
    ): String? = production.currencyChangeReason(pre, post, ignoreVolume)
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
