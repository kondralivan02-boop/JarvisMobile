package io.jarvis.mobile.voice

import java.util.Locale

/**
 * Accept a wake address only at the start of a recognized utterance.
 * Custom names replace (not expand) the default Jarvis/Jarvis aliases.
 * ASR text is a hypothesis; matching it does not authenticate a user.
 */
object VoiceWakePhrase {
    const val DEFAULT_NAME = "Джарвис"
    private val defaultInvocation = Regex(
        """^(?:(?:привет|эй|hello|hey)[\s,.:;!?\-–—]+)?(?:джарвис|дарвис|jarvis)(?=$|[\s,.:;!?\-–—])""",
        RegexOption.IGNORE_CASE
    )
    private val forbiddenNames = setOf(
        "привет", "эй", "hello", "hey",
        "стоп", "отмена", "отмени", "остановить", "прекрати",
        "stop", "cancel"
    )

    /** One word, 2-16 letters; never accept regex syntax or commands as a wake name. */
    fun validateCustomName(raw: String): String? {
        val name = raw.trim()
        if (name.length !in 2..16 || !name.all { it.isLetter() }) return null
        if (name.lowercase(Locale.ROOT) in forbiddenNames) return null
        return name
    }

    private fun invocation(customName: String?): Regex {
        val name = customName?.let(::validateCustomName) ?: return defaultInvocation
        if (name.equals(DEFAULT_NAME, ignoreCase = true) ||
            name.equals("Jarvis", ignoreCase = true)) return defaultInvocation
        return Regex(
            """^(?:(?:привет|эй|hello|hey)[\s,.:;!?\-–—]+)?(?:${Regex.escape(name)})(?=$|[\s,.:;!?\-–—])""",
            RegexOption.IGNORE_CASE
        )
    }

    /**
     * Local-ASR-only recovery for one observed short-name substitution.
     * Restricted to a single, complete wake token. Never accept a following
     * command, a fuzzy substring, or the common Russian word "соло".
     * The foreground service additionally gates this to Lab local hearing.
     */
    fun wakeOnlyLocalVariant(raw: String, customName: String?): String? {
        val name = customName?.let(::validateCustomName) ?: return null
        if (!name.equals("Сол", ignoreCase = true)) return null
        val token = raw.trim().lowercase(Locale.ROOT)
        return if (token in setOf("соу", "соу!", "соу?", "соу.", "соу,")) name else null
    }

    /** Secondary ASR hypotheses may wake the assistant, but must never supply an action. */
    fun wakeOnlyAlternative(hypotheses: List<String>, customName: String? = null): String? {
        if (hypotheses.isEmpty()) return null
        if (commandAfterWake(hypotheses.first(), customName) != null) return null
        return hypotheses.drop(1).take(2).firstOrNull { candidate ->
            candidate.isNotBlank() && commandAfterWake(candidate, customName) == ""
        }?.trim()
    }

    fun commandWithinWakeWindow(raw: String, customName: String? = null): String =
        commandAfterWake(raw, customName) ?: raw.trim()

    /** Null: not addressed; empty: wake-only; otherwise a command. */
    fun commandAfterWake(raw: String, customName: String? = null): String? {
        val text = raw.trim()
        val prefix = invocation(customName).find(text) ?: return null
        return text.substring(prefix.value.length)
            .trim(' ', '\t', '\n', '\r', ',', '.', ':', ';', '-', '!', '?', '–', '—')
    }
}
