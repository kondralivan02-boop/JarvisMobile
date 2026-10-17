package android.content

import android.media.AudioManager

open class Context(var audio: AudioManager?) {
    companion object { const val AUDIO_SERVICE = "audio" }
    open fun getSystemService(name: String): Any? = if (name == AUDIO_SERVICE) audio else null
}
