package io.jarvis.mobile.lab.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Dedicated experimental system-TTS client, not the production voice service's listener.
 * Only a matching onDone/onStop (or a proven unsubmitted request) acknowledges release.
 * Some engines omit onStop after onError/stop; that remains STOPPING, never a timed fake ack.
 */
internal class AndroidSpeechPlayback(
    context: Context,
    private val handler: Handler,
    private val reportIssue: (String) -> Unit = {},
    private val mayPlay: () -> Boolean,
) : SpeechPlayback {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private var listener: (String, PlaybackEnd) -> Unit = { _, _ -> }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var closed = false
    private var pending: Pair<String, String>? = null
    private var submitted: String? = null
    private var focus: AudioFocusRequest? = null
    // Increment when a failed, never-submitted engine is retired. A late
    // platform onInit callback must never change a newer driver's state.
    private var initGeneration = 0L
    private var engineExplicit: String? = null
    private var voiceRetryGeneration = 0L
    private val triedEngines = LinkedHashSet<String>()
    private var discoveredEngines = emptyList<String>()
    private val audits = ArrayList<VoiceAudit>()
    private val auditParts = ArrayList<String>()
    private var languageChecks = 0
    private var languageMisses = 0
    private fun issue(code: String) { runCatching { reportIssue(code) } }
    private fun resetFailedInitialization() {
        check(submitted == null) { "Cannot reset submitted TTS without release witness" }
        handler.removeCallbacks(voiceRetry)
        initGeneration++
        ready = false
        val failed = tts
        tts = null
        runCatching { failed?.shutdown() } // nothing was ever submitted by this engine
    }
    private val initTimeout = Runnable {
        pending?.let {
            issue("TTS_INIT_TIMEOUT")
            reject(it.first)
            resetFailedInitialization()
        }
    }
    private val voiceRetry = Runnable {
        val generation = voiceRetryGeneration
        val explicit = engineExplicit
        if (closed || generation != initGeneration || pending == null) return@Runnable
        onVoices(explicit, generation, allowRetry = false)
    }
    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = terminal(utteranceId, PlaybackEnd.DONE)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = terminal(utteranceId, PlaybackEnd.STOPPED)
        override fun onError(utteranceId: String?) = terminal(utteranceId, PlaybackEnd.ERROR)
        override fun onError(utteranceId: String?, errorCode: Int) = terminal(utteranceId, PlaybackEnd.ERROR)
    }

    override fun listen(listener: (String, PlaybackEnd) -> Unit) { this.listener = listener }

    override fun play(utteranceId: String, text: String) {
        check(Looper.myLooper() == handler.looper)
        if (closed || !mayPlay() || text.length > TextToSpeech.getMaxSpeechInputLength()) {
            issue(if (closed) "TTS_DRIVER_CLOSED" else if (text.length > TextToSpeech.getMaxSpeechInputLength())
                "TTS_TEXT_TOO_LONG" else "TTS_AUDIO_NOT_ADMITTED")
            listener(utteranceId, PlaybackEnd.REJECTED); return
        }
        check(pending == null && submitted == null)
        pending = utteranceId to text
        if (ready) { submit(); return }
        if (tts != null) { issue("TTS_INITIALIZATION_PENDING"); reject(utteranceId); return }
        audits.clear(); auditParts.clear(); triedEngines.clear(); discoveredEngines = emptyList()
        languageChecks = 0; languageMisses = 0
        handler.postDelayed(initTimeout, 10_000)
        val generation = ++initGeneration
        bindEngine(null, generation)
    }

    private fun bindEngine(explicit: String?, generation: Long) {
        engineExplicit = explicit
        val listener = TextToSpeech.OnInitListener { status ->
            handler.post { onEngineInit(status, explicit, generation) }
        }
        // No engine argument binds the platform default. A named engine is tried only after
        // that default exposes no installed offline Russian voice. The public constructor
        // falls back internally if the named engine cannot bind; triedEngines prevents a loop.
        val created = if (explicit.isNullOrBlank()) TextToSpeech(app, listener)
            else TextToSpeech(app, listener, explicit)
        created.setOnUtteranceProgressListener(progressListener)
        tts = created
    }

    private fun onEngineInit(status: Int, explicit: String?, generation: Long) {
        if (closed || generation != initGeneration) return
        handler.removeCallbacks(initTimeout)
        if (status != TextToSpeech.SUCCESS) {
            if (!advanceEngine(explicit)) {
                issue("TTS_ENGINE_INIT_FAILED")
                failUnsubmitted()
            }
            return
        }
        onVoices(explicit, generation, allowRetry = true)
    }

    private fun onVoices(explicit: String?, generation: Long, allowRetry: Boolean) {
        if (closed || generation != initGeneration || pending == null) return
        if (!allowRetry && audits.isNotEmpty()) {
            audits.removeAt(audits.lastIndex)
            if (auditParts.isNotEmpty()) auditParts.removeAt(auditParts.lastIndex)
        }
        val native = tts ?: return
        val inspection = runCatching { inspectVoices(native, explicit) }.getOrElse {
            issue("TTS_INIT_EXCEPTION")
            if (!advanceEngine(explicit)) failUnsubmitted()
            return
        }
        when {
            inspection.voiceName != null && !inspection.setVoiceFailed -> {
                ready = true
                submit()
            }
            inspection.setVoiceFailed -> {
                if (!advanceEngine(explicit)) {
                    issue("TTS_VOICE_SELECTION_FAILED")
                    if (auditParts.isNotEmpty()) issue(voiceAuditIssue(auditParts))
                    failUnsubmitted()
                }
            }
            inspection.listedMissing && allowRetry -> scheduleVoiceRetry(generation)
            else -> if (!advanceEngine(explicit)) finishInventoryFailure()
        }
    }

    private data class Inspection(val voiceName: String?, val listedMissing: Boolean, val setVoiceFailed: Boolean)

    private fun inspectVoices(native: TextToSpeech, explicit: String?): Inspection {
        // getVoices/getVoice run only after onInit SUCCESS. A null list is the framework
        // failure result; an empty list is retried once by the caller.
        val languageStatus = native.setLanguage(Locale.forLanguageTag("ru-RU"))
        languageChecks++
        if (languageStatus < 0) languageMisses++
        val listed = native.voices
        val current = native.voice
        val choice = selectOfflineRussianVoice(current?.let { snapshot(it) }, listed?.map { snapshot(it) })
        audits += choice.audit
        auditParts += voiceAuditFragment(explicit ?: native.defaultEngine, choice.audit)
        val name = choice.voiceName ?: return Inspection(null, listed == null || listed.isEmpty(), false)
        val voice = listed?.firstOrNull { it.name == name } ?: current?.takeIf { it.name == name }
        if (voice == null || native.setVoice(voice) < 0) return Inspection(name, false, true)
        return Inspection(name, false, false)
    }

    private fun snapshot(voice: android.speech.tts.Voice): VoiceSnapshot {
        val locale = voice.locale
        return VoiceSnapshot(
            name = voice.name,
            language = locale.language,
            country = locale.country,
            languageTag = locale.toLanguageTag(),
            iso3Language = runCatching { locale.isO3Language }.getOrNull(),
            networkRequired = voice.isNetworkConnectionRequired,
            features = voice.features,
            quality = voice.quality,
            latency = voice.latency,
        )
    }

    private fun scheduleVoiceRetry(generation: Long) {
        voiceRetryGeneration = generation
        handler.removeCallbacks(voiceRetry)
        handler.postDelayed(voiceRetry, 250)
        handler.postDelayed(initTimeout, 10_000)
    }

    private fun finishInventoryFailure() {
        val reason = aggregateOfflineVoiceFailure(
            audits.toList(),
            languageUnavailable = languageChecks > 0 && languageMisses == languageChecks,
        )
        if (reason == "TTS_RU_LANGUAGE_UNAVAILABLE") issue(reason) else {
            issue("TTS_NO_OFFLINE_RU_VOICE")
            issue(reason)
        }
        if (auditParts.isNotEmpty()) issue(voiceAuditIssue(auditParts))
        failUnsubmitted()
    }

    private fun failUnsubmitted() {
        pending?.let { reject(it.first) }
        resetFailedInitialization()
    }

    private fun advanceEngine(explicit: String?): Boolean {
        val native = tts ?: return false
        val next = runCatching { nextEngine(explicit, native) }.getOrNull() ?: return false
        resetFailedInitialization()
        if (pending == null || closed) return false
        handler.postDelayed(initTimeout, 10_000)
        val generation = ++initGeneration
        bindEngine(next, generation)
        return true
    }

    private fun nextEngine(explicit: String?, native: TextToSpeech): String? {
        if (!explicit.isNullOrBlank()) triedEngines += explicit
        val defaultName = native.defaultEngine?.trim().orEmpty()
        if (defaultName.isNotEmpty()) triedEngines += defaultName
        val seen = native.engines.map { it.name.trim() }.filter { it.isNotEmpty() }
        if (seen.isNotEmpty()) discoveredEngines = seen
        val preferred = defaultName.ifEmpty { null }
        return orderedEnginePackages(preferred, discoveredEngines).firstOrNull { it !in triedEngines }
    }

    private fun submit() {
        val request = pending ?: return
        if (!ready || closed || !mayPlay()) {
            issue("TTS_AUDIO_NOT_ADMITTED"); reject(request.first); return
        }
        try { submitReady(request) }
        catch (_: Exception) {
            issue("TTS_SUBMISSION_EXCEPTION")
            if (submitted == request.first) {
                listener(request.first, PlaybackEnd.ERROR)
                runCatching { tts?.stop() }
            } else reject(request.first)
        }
    }

    private fun submitReady(request: Pair<String, String>) {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val focusUtteranceId = request.first // do not retain the speech text in a focus listener
        val audioFocus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener({ change ->
                if (change < 0 && submitted == focusUtteranceId) stop(focusUtteranceId)
            }, handler).build()
        if (audio == null || audio.requestAudioFocus(audioFocus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            issue("TTS_AUDIO_FOCUS_DENIED"); reject(request.first); return
        }
        focus = audioFocus
        pending = null; submitted = request.first
        tts?.setAudioAttributes(attributes)
        if (tts?.speak(request.second, TextToSpeech.QUEUE_ADD, null, request.first) == TextToSpeech.ERROR) {
            issue("TTS_SPEAK_REJECTED")
            submitted = null; releaseFocus()
            listener(request.first, PlaybackEnd.REJECTED)
        }
    }

    private fun reject(id: String) {
        if (pending?.first == id) pending = null
        handler.removeCallbacks(initTimeout)
        handler.removeCallbacks(voiceRetry)
        listener(id, PlaybackEnd.REJECTED)
    }

    private fun terminal(id: String?, event: PlaybackEnd) { handler.post {
        if (id == null || id != submitted) return@post
        if (event == PlaybackEnd.ERROR) issue("TTS_PLATFORM_PLAYBACK_ERROR")
        if (event != PlaybackEnd.ERROR) { submitted = null; releaseFocus() }
        listener(id, event)
        if (event == PlaybackEnd.ERROR) runCatching { tts?.stop() } // never substitute return for onStop
    } }

    override fun stop(utteranceId: String) {
        check(Looper.myLooper() == handler.looper)
        if (pending?.first == utteranceId) {
            pending = null
            handler.removeCallbacks(initTimeout)
            handler.removeCallbacks(voiceRetry)
            listener(utteranceId, PlaybackEnd.STOPPED) // proven never submitted
        } else if (submitted == utteranceId) tts?.stop()
    }

    private fun releaseFocus() { focus?.let { audio?.abandonAudioFocusRequest(it) }; focus = null }

    override fun close() {
        check(Looper.myLooper() == handler.looper)
        check(pending == null && submitted == null) { "Playback release is not witnessed" }
        closed = true
        handler.removeCallbacks(initTimeout)
        handler.removeCallbacks(voiceRetry)
        releaseFocus()
        tts?.shutdown(); tts = null; ready = false
    }
}
