package io.jarvis.mobile.ui

object RuntimePresentation {
    fun tts(active: Boolean) = Unit
    fun listening() = Unit
    fun recognizing() = Unit
    fun recognized(text: String) = Unit
    fun userSpeech(active: Boolean) = Unit
}
