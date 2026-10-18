package io.jarvis.mobile.voice

/** User's persistent Lab-only microphone privacy veto. No auto-restart on unmute. */
object LabMicrophonePrivacyGate {
    const val PREFERENCES = "hearing"
    const val MUTED_KEY = "microphone_privacy_muted"

    fun mayCapture(isLab: Boolean, muted: Boolean): Boolean = !isLab || !muted

    enum class CaptureTransition { PAUSE, RESUME, NONE }

    /** The microphone is separate from agent tasks, service lifetime and TTS. */
    fun transition(muted: Boolean, serviceRunning: Boolean): CaptureTransition = when {
        !serviceRunning -> CaptureTransition.NONE
        muted -> CaptureTransition.PAUSE
        else -> CaptureTransition.RESUME
    }
}
