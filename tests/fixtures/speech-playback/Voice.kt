package io.jarvis.mobile.voice

object VoiceForegroundService { var serviceRunning = false; const val ACTION_SPEAK = "SPEAK" }
object LabMicrophonePrivacyGate {
    const val PREFERENCES = "test"
    const val MUTED_KEY = "muted"
    fun mayCapture(isLab: Boolean, muted: Boolean) = !isLab || !muted
}
