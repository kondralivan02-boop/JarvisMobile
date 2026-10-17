package io.jarvis.mobile.voice

/**
 * User-visible status for an already-running microphone listener.
 * A UI label is not proof that the Android service will survive task removal.
 * No audio, transcripts, task arguments, identities or secrets are retained.
 */
internal object VoiceListeningNotification {
    fun status(wakeName: String, processing: Boolean): String =
        if (processing) "Слушаю «Стоп» или «$wakeName»"
        else "Слушаю «$wakeName»"

    fun title(isLab: Boolean): String =
        if (isLab) "Jarvis Lab · Voice mode" else "Jarvis Mobile · Voice mode"
}
