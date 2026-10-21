package android.speech.tts

data class Voice(
    val name: String,
    val locale: java.util.Locale,
    val isNetworkConnectionRequired: Boolean,
    val features: Set<String> = emptySet(),
    val quality: Int = 300,
    val latency: Int = 300,
)
abstract class UtteranceProgressListener {
    abstract fun onStart(utteranceId: String?)
    abstract fun onDone(utteranceId: String?)
    abstract fun onError(utteranceId: String?)
    open fun onError(utteranceId: String?, errorCode: Int) = onError(utteranceId)
    open fun onStop(utteranceId: String?, interrupted: Boolean) = Unit
}
class TextToSpeech(context: android.content.Context, val init: (Int) -> Unit) {
    fun interface OnInitListener { fun onInit(status: Int) }
    class EngineInfo(val name: String)
    constructor(context: android.content.Context, listener: OnInitListener) : this(context, { listener.onInit(it) })
    constructor(context: android.content.Context, listener: OnInitListener, engine: String) : this(context, listener) {
        requestedEngine = engine
        prepared[engine]?.let { preset ->
            voice = preset.voice
            if (preset.voices != null) voices = preset.voices
            languageResult = preset.languageResult
        }
    }
    private class Preset(val voice: Voice?, val voices: Set<Voice>?, val languageResult: Int)
    companion object {
        const val SUCCESS = 0; const val ERROR = -1; const val QUEUE_ADD = 1; const val QUEUE_FLUSH = 0
        fun getMaxSpeechInputLength() = 4000
        lateinit var latest: TextToSpeech
        private val prepared = HashMap<String, Preset>()
        fun prepareEngine(name: String, voice: Voice?, voices: Set<Voice>?, languageResult: Int = SUCCESS) {
            prepared[name] = Preset(voice, voices, languageResult)
        }
        fun clearPreparedEngines() { prepared.clear() }
    }
    init { latest = this }
    lateinit var listener: UtteranceProgressListener
    var speaks = 0; var stops = 0; var shutdowns = 0; var id = ""
    var speakResult = SUCCESS; var languageThrows = false; var languageResult = SUCCESS; var voiceResult = SUCCESS
    var requestedEngine: String? = null
    var defaultEngine: String? = null
    var engines: List<EngineInfo> = emptyList()
    var language: java.util.Locale = java.util.Locale.forLanguageTag("ru-RU")
    var voice: Voice? = Voice("offline-ru", java.util.Locale.forLanguageTag("ru-RU"), false)
        private set
    var voicesOverride: (() -> Set<Voice>?)? = null
    var voices: Set<Voice>? = setOf(checkNotNull(voice))
        get() = if (voicesOverride != null) voicesOverride!!.invoke() else field
        set(value) { field = value }
    fun clearVoice() { voice = null }
    fun setVoice(value: Voice): Int { voice = value; return voiceResult }
    fun setLanguage(locale: java.util.Locale): Int { if (languageThrows) error("language failure"); return languageResult }
    fun setOnUtteranceProgressListener(l: UtteranceProgressListener) { listener = l }
    fun setAudioAttributes(a: android.media.AudioAttributes) = Unit
    fun speak(text: String, queue: Int, params: Any?, utteranceId: String?): Int { speaks++; id = utteranceId.orEmpty(); return speakResult }
    fun stop(): Int { stops++; return SUCCESS }
    fun shutdown() { shutdowns++ }
}
