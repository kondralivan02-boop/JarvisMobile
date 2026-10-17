package io.jarvis.mobile.hearing

/**
 * Lab-only, process-local, passive microphone health counters.
 * No PCM, amplitudes, transcripts, identifiers, permissions or commands are saved.
 * A zero-filled read is NOT evidence of Android capture silencing.
 */
internal object CaptureHealthTrace {
    enum class Phase { NEVER, OPENING, RECORDING, STOPPED, CLOSED, FAILED }

    data class Snapshot(
        val sessions: Int,
        val phase: Phase,
        val reads: Long,
        val samples: Long,
        val nonzeroReads: Long,
        val zeroReads: Long,
        val frameAgeMs: Long?,
        val activeMs: Long?,
        val clientSilenced: Boolean?,
        val silencedSessions: Int,
        val lastSilencedAgeMs: Long?,
        val readFailures: Int,
        val lastFailureCode: Int?
    )

    private var sessions = 0
    private var phase = Phase.NEVER
    private var reads = 0L
    private var samples = 0L
    private var nonzeroReads = 0L
    private var zeroReads = 0L
    private var startedAtNanos = 0L
    private var lastReadNanos = 0L
    private var silenced: Boolean? = null
    private var seenSilencedInSession = false
    private var silencedSessions = 0
    private var lastSilencedNanos = 0L
    private var readFailures = 0
    private var lastFailureCode: Int? = null

    @Synchronized fun opening() {
        sessions++
        phase = Phase.OPENING
        reads = 0
        samples = 0
        nonzeroReads = 0
        zeroReads = 0
        startedAtNanos = 0
        lastReadNanos = 0
        silenced = null
        seenSilencedInSession = false
        lastFailureCode = null
    }

    @Synchronized fun recording(nowNanos: Long = System.nanoTime()) {
        phase = Phase.RECORDING
        startedAtNanos = nowNanos
    }

    @Synchronized fun read(count: Int, anyNonzero: Boolean, nowNanos: Long = System.nanoTime()) {
        if (phase != Phase.RECORDING || count <= 0) return
        reads++
        samples += count
        if (anyNonzero) nonzeroReads++ else zeroReads++
        lastReadNanos = nowNanos
    }

    @Synchronized fun clientSilenced(value: Boolean, nowNanos: Long = System.nanoTime()) {
        if (phase != Phase.RECORDING) return
        silenced = value
        if (value) {
            if (!seenSilencedInSession) {
                silencedSessions++
                seenSilencedInSession = true
            }
            lastSilencedNanos = nowNanos
        }
    }

    @Synchronized fun failure(code: Int) {
        readFailures++
        lastFailureCode = code
        phase = Phase.FAILED
    }

    @Synchronized fun stopped() {
        if (phase == Phase.RECORDING) phase = Phase.STOPPED
    }

    @Synchronized fun closed() {
        if (phase != Phase.NEVER) phase = Phase.CLOSED
    }

    @Synchronized fun snapshot(nowNanos: Long = System.nanoTime()): Snapshot {
        fun age(nanos: Long): Long? =
            if (nanos <= 0L || nowNanos < nanos) null else (nowNanos - nanos) / 1_000_000L
        return Snapshot(
            sessions = sessions,
            phase = phase,
            reads = reads,
            samples = samples,
            nonzeroReads = nonzeroReads,
            zeroReads = zeroReads,
            frameAgeMs = if (phase == Phase.RECORDING) age(lastReadNanos) ?: age(startedAtNanos) else null,
            activeMs = if (phase == Phase.RECORDING) age(startedAtNanos) else null,
            clientSilenced = silenced,
            silencedSessions = silencedSessions,
            lastSilencedAgeMs = age(lastSilencedNanos),
            readFailures = readFailures,
            lastFailureCode = lastFailureCode
        )
    }

    fun diagnostic(s: Snapshot = snapshot()): String =
        "scope=process-local sessions=${s.sessions} phase=${s.phase}" +
        " reads=${s.reads} samples=${s.samples}" +
        " nonzero_reads=${s.nonzeroReads} zero_reads=${s.zeroReads}" +
        " frame_age_ms=${s.frameAgeMs ?: "unknown"}" +
        " active_ms=${s.activeMs ?: "none"}" +
        " client_silenced=${s.clientSilenced?.toString() ?: "unknown"}" +
        " silenced_sessions=${s.silencedSessions}" +
        " last_silenced_age_ms=${s.lastSilencedAgeMs ?: "none"}" +
        " read_failures=${s.readFailures} last_failure_code=${s.lastFailureCode ?: "none"}" +
        "; nonzero PCM does not prove correct STT; all-zero PCM does not prove OS silencing"

    @Synchronized internal fun resetForTest() {
        sessions = 0
        phase = Phase.NEVER
        reads = 0
        samples = 0
        nonzeroReads = 0
        zeroReads = 0
        startedAtNanos = 0
        lastReadNanos = 0
        silenced = null
        seenSilencedInSession = false
        silencedSessions = 0
        lastSilencedNanos = 0
        readFailures = 0
        lastFailureCode = null
    }
}
