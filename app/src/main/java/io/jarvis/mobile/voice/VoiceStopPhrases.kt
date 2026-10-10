package io.jarvis.mobile.voice

import java.util.Locale

/** Exact whole-utterance stop commands, not substring matches in user requests. */
object VoiceStopPhrases {
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val commands = setOf(
        "стоп", "остановить", "отмена", "отмени", "прекрати",
        "джарвис стоп", "стоп джарвис",
        "джарвис остановить", "джарвис отмени", "джарвис отмена",
        "джарвис прекрати",
        "jarvis stop", "stop jarvis", "cancel"
    )

    fun matches(raw: String): Boolean {
        val phrase = raw.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(separators, " ")
            .trim()
        return phrase in commands
    }
}
