package android.media

class AudioAttributes {
    class Builder { fun setUsage(x: Int) = this; fun setContentType(x: Int) = this; fun build() = AudioAttributes() }
    companion object { const val USAGE_ASSISTANT = 16; const val CONTENT_TYPE_SPEECH = 1 }
}
class AudioFocusRequest {
    class Builder(x: Int) {
        fun setAudioAttributes(x: AudioAttributes) = this
        fun setOnAudioFocusChangeListener(x: (Int) -> Unit, handler: android.os.Handler) = this
        fun build() = AudioFocusRequest()
    }
}
class AudioManager {
    var granted = true
    var abandonCalls = 0
    fun requestAudioFocus(x: AudioFocusRequest) = if (granted) 1 else 0
    fun abandonAudioFocusRequest(x: AudioFocusRequest) { abandonCalls++ }
    companion object { const val AUDIOFOCUS_GAIN_TRANSIENT = 2; const val AUDIOFOCUS_REQUEST_GRANTED = 1 }
}
