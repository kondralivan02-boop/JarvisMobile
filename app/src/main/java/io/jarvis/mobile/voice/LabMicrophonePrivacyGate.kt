package io.jarvis.mobile.voice

/** User's persistent Lab-only microphone privacy veto. No auto-restart on unmute. */
object LabMicrophonePrivacyGate {
    const val PREFERENCES = "hearing"
    const val MUTED_KEY = "microphone_privacy_muted"

    fun mayCapture(isLab: Boolean, muted: Boolean): Boolean = !isLab || !muted
}
