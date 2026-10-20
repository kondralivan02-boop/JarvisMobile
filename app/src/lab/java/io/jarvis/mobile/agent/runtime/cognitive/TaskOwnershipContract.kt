package io.jarvis.mobile.agent.runtime.cognitive

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Lab-only owner binding for one user task. It is a consistency envelope, not
 * authentication, permission, a planner, or an Android execution gate.
 *
 * A2.2: ownership state lives in a [Store]. The default [production] store is
 * process-wide for real user / [CognitiveShadowLabAdapter] observes.
 * Diagnostic Isolated runs get a **separate** [Store] so concurrent
 * [CognitiveShadowDiagAdapter] observes cannot supersede production ownership
 * (and vice versa). Model, CELL and reasoning results still grant no Android authority.
 *
 * Within one store: at most one binding is live. Re-issue supersedes the previous
 * owner. STOP/cancel drops that store's live slot. [restart] clears the live slot
 * but never rewinds [Identity.ownerGeneration].
 */
object TaskOwnershipContract {
    const val LIVE_INTEGRATION_ENABLED: Boolean = false

    data class Identity(
        val shadowTaskId: Long,
        val cognitiveTaskId: Long,
        val ledgerTaskId: Long,
        val sessionGeneration: Long,
        /** TaskContext freshness token. Distinct from sessionGeneration. */
        val requestGeneration: Long,
        val cancellationEpoch: Long,
        val meaningRevision: Long,
        val worldEpoch: Long,
        val ownerGeneration: Long
    ) {
        init {
            require(shadowTaskId > 0 && cognitiveTaskId > 0 && ledgerTaskId > 0)
            require(shadowTaskId != cognitiveTaskId && shadowTaskId != ledgerTaskId &&
                cognitiveTaskId != ledgerTaskId)
            require(sessionGeneration >= 0 && requestGeneration > 0 &&
                cancellationEpoch >= 0 && meaningRevision > 0 && worldEpoch > 0)
            require(ownerGeneration > 0)
        }
    }

    /**
     * Per-realm ownership slot. Production and diagnostic Isolated each hold
     * their own instance; they do not share [live].
     */
    class Store {
        private var nextOwnerGeneration = 0L
        private var live: Binding? = null
        private val gate = Any()

        /** Test hooks: fire after live is published, await outside the store lock. */
        @Volatile var enteredIssueLatch: CountDownLatch? = null
        @Volatile var continueIssueLatch: CountDownLatch? = null
        @Volatile var issueHookAwaitMs: Long = 5_000L

        fun clearIssueHooks() {
            enteredIssueLatch = null
            continueIssueLatch = null
        }

        fun liveOwner(): Binding? = synchronized(gate) { live }

        fun issue(
            shadowTaskId: Long,
            cognitiveTaskId: Long,
            ledgerTaskId: Long,
            sessionGeneration: Long,
            requestGeneration: Long,
            cancellationEpoch: Long,
            meaningRevision: Long,
            worldEpoch: Long
        ): Binding {
            check(!LIVE_INTEGRATION_ENABLED) { "LIVE_INTEGRATION_DISABLED" }
            val binding: Binding
            synchronized(gate) {
                val generation = ++nextOwnerGeneration
                binding = Binding.create(
                    Identity(
                        shadowTaskId, cognitiveTaskId, ledgerTaskId,
                        sessionGeneration, requestGeneration, cancellationEpoch,
                        meaningRevision, worldEpoch, generation
                    ),
                    this
                )
                // Supersede any previous live owner **in this store only**.
                live = binding
            }
            // Hooks outside the lock so a peer store/thread can issue concurrently.
            // One-shot: clear after the first wait so a multi-observe runAuto is not stuck.
            val entered = enteredIssueLatch
            val cont = continueIssueLatch
            enteredIssueLatch = null
            continueIssueLatch = null
            entered?.countDown()
            if (cont != null && !cont.await(issueHookAwaitMs, TimeUnit.MILLISECONDS)) {
                // Timed out waiting for test release — still return binding; caller
                // may observe STALE/NO_OWNER if a peer superseded meanwhile (same store).
            }
            return binding
        }

        /** STOP / caller cancellation of the live owner in this store. */
        fun cancel(binding: Binding) {
            synchronized(gate) {
                if (live === binding) {
                    live = null
                }
            }
        }

        /**
         * Process/test reset of this store's live slot. Restores no authority.
         * Does not rewind ownerGeneration.
         */
        fun restart() {
            synchronized(gate) {
                live = null
            }
        }
    }

    /** Process-wide production ownership realm (user / LabAdapter path). */
    val production: Store = Store()

    private val overrideStore = ThreadLocal<Store?>()

    private fun active(): Store = overrideStore.get() ?: production

    /**
     * Run [block] with [store] as the active ownership realm on this thread.
     * Nested calls restore the previous override.
     */
    fun <T> withStore(store: Store, block: () -> T): T {
        val previous = overrideStore.get()
        overrideStore.set(store)
        return try {
            block()
        } finally {
            if (previous == null) overrideStore.remove() else overrideStore.set(previous)
        }
    }

    class Binding private constructor(
        val identity: Identity,
        internal val store: Store
    ) {
        val authorityGranted: Boolean get() = false
        val deviceEffectVerified: Boolean get() = false
        val taskCompleted: Boolean get() = false
        val androidDispatched: Boolean get() = false

        /**
         * True only while this exact binding instance is the live owner **of its
         * [store]** and the caller-supplied live fields still match the frozen identity.
         */
        fun current(
            active: Boolean,
            sessionGeneration: Long,
            requestGeneration: Long,
            cancellationEpoch: Long,
            meaningRevision: Long,
            worldEpoch: Long
        ): Boolean {
            val live = store.liveOwner() ?: return false
            return live === this &&
                active &&
                sessionGeneration == identity.sessionGeneration &&
                requestGeneration == identity.requestGeneration &&
                cancellationEpoch == identity.cancellationEpoch &&
                meaningRevision == identity.meaningRevision &&
                worldEpoch == identity.worldEpoch
        }

        companion object {
            internal fun create(identity: Identity, store: Store): Binding =
                Binding(identity, store)
        }
    }

    fun liveOwner(): Binding? = active().liveOwner()

    fun issue(
        shadowTaskId: Long,
        cognitiveTaskId: Long,
        ledgerTaskId: Long,
        sessionGeneration: Long,
        requestGeneration: Long,
        cancellationEpoch: Long,
        meaningRevision: Long,
        worldEpoch: Long
    ): Binding = active().issue(
        shadowTaskId, cognitiveTaskId, ledgerTaskId,
        sessionGeneration, requestGeneration, cancellationEpoch,
        meaningRevision, worldEpoch
    )

    /** Cancels [binding] in **its** store (not merely the thread-active store). */
    fun cancel(binding: Binding) {
        binding.store.cancel(binding)
    }

    /** Clears the thread-active store's live slot (production unless [withStore]). */
    fun restart() {
        active().restart()
    }
}
