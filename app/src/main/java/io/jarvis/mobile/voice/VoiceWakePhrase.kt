package io.jarvis.mobile.voice

/**
 * Accepts a direct address to Jarvis at the start of the utterance,
 * optionally preceded by a short greeting. Never search the middle of speech:
 * a quoted name or part of another word is not an activation.
 *
 * A null result means no valid wake address. An empty string is wake-only,
 * so VoiceForegroundService can preserve its existing follow-up window.
 */
object VoiceWakePhrase {
    private val invocation = Regex(
        """^(?:(?:привет|эй|hello|hey)[\s,.:;!?\-–—]+)?(?:джарвис|jarvis)(?=$|[\s,.:;!?\-–—])""",
        RegexOption.IGNORE_CASE
    )

    /**
     * The wake word is optional only while a previously opened follow-up window
     * is still valid. Repeated direct address must be removed before exact local
     * routing; a second wake-only utterance returns an empty command.
     */
    fun commandWithinWakeWindow(raw: String): String =
        commandAfterWake(raw) ?: raw.trim()

    fun commandAfterWake(raw: String): String? {
        val text = raw.trim()
        val prefix = invocation.find(text) ?: return null
        return text.substring(prefix.value.length)
            .trim(' ', '\t', '\n', '\r', ',', '.', ':', ';', '-', '!', '?', '–', '—')
    }
}
