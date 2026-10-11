package io.jarvis.mobile.visionbridge

/**
 * Pure-JVM reference gate for synthetic screen frames. NOT a network transport or
 * an authentication implementation; the caller must independently verify peer
 * identity, obtain explicit user consent, and select the capture source with
 * Windows' UI before invoking approve().
 *
 * A Grant is a process-local identity token, not network authentication,
 * and is revoked by stop(). Never serialize it or accept one from the network.
 * Neither JPEG content nor secrets are stored between calls.
 */
class VisionBridgeFrameGate(
    private val monotonicMs: () -> Long,
    private val minFrameIntervalMs: Long = 2_000L,
    private val maxFrameBytes: Int = 1_500_000
) {
    enum class State { IDLE, PENDING, SHARING, STOPPED }

    class Grant internal constructor(internal val generation: Long)

    private var state = State.IDLE
    private var generation = 0L
    private var activeGrant: Grant? = null
    private var fingerprint: String? = null
    private var sourceId: String? = null
    private var pendingSince = 0L
    private var approvedAt = 0L
    private var ttlMs = 0L
    private var lastAcceptedAt: Long? = null
    private var lastSequence = -1L

    init {
        require(minFrameIntervalMs >= 0L)
        require(maxFrameBytes in 4..8_000_000)
    }

    @Synchronized
    fun snapshot(): State = state

    /** Requests a grant, but does NOT authenticate the peer or start capture. */
    @Synchronized
    fun beginPending(peerFingerprint: String): Grant? {
        if (state != State.IDLE && state != State.STOPPED) return null
        if (!SHA256_HEX.matches(peerFingerprint)) return null
        generation += 1L
        fingerprint = peerFingerprint.lowercase()
        sourceId = null
        pendingSince = monotonicMs()
        approvedAt = 0L
        ttlMs = 0L
        lastAcceptedAt = null
        lastSequence = -1L
        state = State.PENDING
        return Grant(generation).also { activeGrant = it }
    }

    /**
     * Only the local consent/authentication controller may call this method.
     * Inputs are NOT cryptographically verified by this class.
     * Pending grants last at most two minutes.
     */
    @Synchronized
    fun approve(
        grant: Grant?,
        authenticatedPeerFingerprint: String,
        selectedSourceId: String,
        sharingTtlMs: Long = 300_000L
    ): Boolean {
        if (state != State.PENDING || grant !== activeGrant) return false
        val now = monotonicMs()
        if (now < pendingSince || now - pendingSince >= PENDING_TTL_MS) {
            stop()
            return false
        }
        if (authenticatedPeerFingerprint.lowercase() != fingerprint ||
            selectedSourceId.isBlank() || selectedSourceId.length > 256 ||
            sharingTtlMs !in 1L..MAX_SHARING_TTL_MS
        ) return false

        sourceId = selectedSourceId
        approvedAt = now
        ttlMs = sharingTtlMs
        lastAcceptedAt = null
        lastSequence = -1L
        state = State.SHARING
        return true
    }

    /**
     * Accept only an authenticated source's next bounded JPEG frame.
     * The output is a defensive copy. This lightweight SOI/EOI check is NOT a
     * full JPEG decode or malware/content inspection.
     */
    @Synchronized
    fun acceptFrame(
        grant: Grant?,
        peerFingerprint: String,
        capturedSourceId: String,
        sequence: Long,
        jpeg: ByteArray
    ): ByteArray? {
        if (state != State.SHARING || grant !== activeGrant) return null
        val now = monotonicMs()
        if (now < approvedAt || now - approvedAt >= ttlMs) {
            stop()
            return null
        }
        if (peerFingerprint.lowercase() != fingerprint ||
            capturedSourceId != sourceId || sequence <= lastSequence ||
            jpeg.size > maxFrameBytes || jpeg.size < 4 ||
            jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte() ||
            jpeg[jpeg.lastIndex - 1] != 0xFF.toByte() ||
            jpeg[jpeg.lastIndex] != 0xD9.toByte()
        ) return null

        val previousAt = lastAcceptedAt
        if (previousAt != null && (now < previousAt || now - previousAt < minFrameIntervalMs)) {
            return null
        }
        lastAcceptedAt = now
        lastSequence = sequence
        return jpeg.copyOf()
    }

    /**
     * Local stop revokes the gate immediately. It cannot retract a frame already
     * returned or transmitted; the companion must stop its capture source too.
     */
    @Synchronized
    fun stop() {
        generation += 1L
        fingerprint = null
        activeGrant = null
        sourceId = null
        pendingSince = 0L
        approvedAt = 0L
        ttlMs = 0L
        lastAcceptedAt = null
        lastSequence = -1L
        state = State.STOPPED
    }

    companion object {
        private val SHA256_HEX = Regex("^[a-fA-F0-9]{64}$")
        private const val PENDING_TTL_MS = 120_000L
        private const val MAX_SHARING_TTL_MS = 3_600_000L
    }
}
