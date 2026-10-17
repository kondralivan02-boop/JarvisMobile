package io.jarvis.mobile.voice

/**
 * Passive lifecycle decisions only. Android permission and microphone service
 * ownership stay in the existing VoiceForegroundService. No background start,
 * wake recognition, execution or authority can be granted by this policy.
 */
object LabWakeStandbyPolicy {
    enum class StartOrigin { EXPLICIT_USER, ANDROID_STICKY_RESTART }

    /** A null Intent is never consent: a restart needs prior explicit arming. */
    fun allowStart(isLab: Boolean, recoveryEnabled: Boolean, armed: Boolean,
                   origin: StartOrigin): Boolean = when (origin) {
        StartOrigin.EXPLICIT_USER -> true
        StartOrigin.ANDROID_STICKY_RESTART -> isLab && recoveryEnabled && armed
    }

    /** The service must already be active; this method never starts one. */
    fun keepStarted(isLab: Boolean, recoveryEnabled: Boolean,
                    armed: Boolean, running: Boolean): Boolean =
        isLab && recoveryEnabled && armed && running

    /** Lab must not make unsolicited cloud requests before a wake + command. */
    fun preloadCloudCatalog(isLab: Boolean, localOnly: Boolean): Boolean =
        !isLab && !localOnly
}
