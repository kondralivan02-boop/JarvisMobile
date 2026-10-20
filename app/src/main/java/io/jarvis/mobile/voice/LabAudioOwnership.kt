package io.jarvis.mobile.voice

/** Process-local resource interlock, NOT Android authority. Callers opt in only for
 * the exact Lab package. Legacy leases cover the client lifetime, including queued
 * callbacks. Missing/unidentifiable release fails closed for the experiment only.
 * No context, transcript, preference or callback is retained by this registry.
 */
class LabAudioOwnership {
    private val monitor = Any()
    private val legacy = HashSet<Legacy>()
    private var experiment: Experiment? = null
    private var uncertain = false

    fun enterLegacy(): Legacy? = synchronized(monitor) {
        if (experiment != null) return null
        if (legacy.size >= 64) { uncertain = true; legacy.clear() }
        Legacy().also { if (!uncertain) legacy.add(it) }
    }

    fun tryExperiment(): Experiment? = synchronized(monitor) {
        if (experiment != null || legacy.isNotEmpty() || uncertain) return null
        Experiment().also { experiment = it }
    }

    fun experimentHeld(): Boolean = synchronized(monitor) { experiment != null }

    inner class Experiment internal constructor() {
        fun owned(): Boolean = synchronized(monitor) { experiment === this }
        fun release() = synchronized(monitor) { if (experiment === this) experiment = null }
    }

    inner class Legacy internal constructor() {
        private var retired = false
        private var nativeIdle = true
        private var recognizing = false
        private var ambiguous = false
        private val utterances = HashSet<String>()
        fun mayUse(): Boolean = synchronized(monitor) { !retired && experiment == null }
        fun quiescent(): Boolean = synchronized(monitor) {
            nativeIdle && !recognizing && !ambiguous && utterances.isEmpty()
        }
        fun recognitionStarted() = synchronized(monitor) {
            if (recognizing) ambiguous = true // no request ID in SpeechRecognizer callbacks
            recognizing = true
        }
        fun recognitionFinished() = synchronized(monitor) { recognizing = false; releaseIfReady() }
        fun ttsStarted(id: String) = synchronized(monitor) {
            if (utterances.size < 16) utterances.add(id) else ambiguous = true
        }
        fun ttsReleased(id: String?) = synchronized(monitor) { utterances.remove(id); releaseIfReady() }
        fun awaitNativeRelease() = synchronized(monitor) { nativeIdle = false }
        fun nativeReleased() = synchronized(monitor) { nativeIdle = true; releaseIfReady() }
        fun retire() = synchronized(monitor) { retired = true; releaseIfReady() }
        private fun releaseIfReady() {
            if (retired && nativeIdle && !recognizing && !ambiguous && utterances.isEmpty()) legacy.remove(this)
        }
    }

    companion object { val process = LabAudioOwnership() }
}
