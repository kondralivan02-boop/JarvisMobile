package io.jarvis.mobile.voice

import io.jarvis.mobile.BuildConfig
import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.runtime.AgentRuntime
import io.jarvis.mobile.agent.runtime.LocalBrainShadowObserver
import io.jarvis.mobile.agent.runtime.TaskContext
import java.util.Locale

/** Read-only Lab shadow. Called only for commands accepted by the existing wake gate. */
object VoiceClarificationShadow {
    private const val WINDOW_MS = 10_000L
    private val firstTurns = setOf("убавь громкость", "уменьши громкость", "сделай громкость тише")
    private val quantity = Regex(
        """^на (одно|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять|10|[1-9]) делени(?:е|я|й)$"""
    )
    private val words = mapOf(
        "одно" to 1, "два" to 2, "две" to 2, "три" to 3, "четыре" to 4,
        "пять" to 5, "шесть" to 6, "семь" to 7, "восемь" to 8,
        "девять" to 9, "десять" to 10
    )
    private data class Pending(val token: TaskContext.MeaningToken, val startedMs: Long, val untilMs: Long)
    private var pending: Pending? = null
    private var ownedToken: TaskContext.MeaningToken? = null

    private fun forget() {
        pending = null
        val token = ownedToken
        ownedToken = null
        val task = TaskContext.current()
        if (token != null && task?.taskId == token.taskId &&
            task.requestGeneration == token.generation) TaskContext.cancel(task)
    }

    /** STOP and service destruction clear only the owned shadow context. */
    @Synchronized fun reset() = forget()

    private fun normalized(command: String): String =
        command.trim().lowercase(Locale.ROOT).replace('ё', 'е')

    /**
     * Quarantine only exact supported shadow phrases, and only while the Lab
     * observer is enabled. This check is intentionally independent of whether
     * the optional meaning computation succeeds: an exception must not turn a
     * shadow-only utterance into an Android/cloud execution request.
     */
    fun shouldQuarantine(command: String): Boolean {
        if (command.length !in 1..128 ||
            !BuildConfig.APPLICATION_ID.endsWith(".lab") ||
            !BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED ||
            !LocalBrainShadowObserver.enabled()) return false
        val text = normalized(command)
        // Fail closed for unsupported modifiers/conditions on the same volume
        // intent. Only the exact grammar reaches TaskContext; near-misses are
        // blocked from cloud/Android instead of being silently reinterpreted.
        val volumePrefix = firstTurns.any { phrase ->
            text.startsWith(phrase) &&
                (text.length == phrase.length || !text[phrase.length].isLetterOrDigit())
        }
        val quantityPrefix = text.startsWith("на ") && "делени" in text
        return volumePrefix || quantityPrefix
    }

    /**
     * Non-null means only that a strict two-turn shadow meaning was observed.
     * Never returns routing decisions, Android authority or device evidence.
     */
    @Synchronized
    fun observeAccepted(command: String, turnId: String, nowMs: Long): TaskContext.MeaningSnapshot? {
        if (!BuildConfig.APPLICATION_ID.endsWith(".lab") || !BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED ||
            !LocalBrainShadowObserver.enabled() || command.length !in 1..128 ||
            turnId.length !in 1..128 || turnId.isBlank() ||
            nowMs < 0L || nowMs > Long.MAX_VALUE - WINDOW_MS) {
            forget()
            return null
        }
        val normalized = normalized(command)
        val epoch = AgentCommandCancellation.snapshot()
        val current = pending
        if (current != null && nowMs in current.startedMs..current.untilMs &&
            AgentCommandCancellation.isActive(current.token.epoch) && epoch == current.token.epoch) {
            val match = quantity.matchEntire(normalized)
            if (match != null) {
                val word = match.groupValues[1]
                val steps = word.toIntOrNull() ?: words[word]
                pending = null
                val filled = steps?.let {
                    AgentRuntime.clarifyShadowMeaning(
                        current.token, it, TaskContext.Turn(turnId, TaskContext.Origin.USER_TURN)
                    )
                }
                if (filled == null) forget() else ownedToken = filled.token
                return filled
            }
        }
        // No inheritance after unrelated, stale, reversed-time or expired turns.
        forget()
        if (normalized !in firstTurns || !AgentCommandCancellation.isActive(epoch)) return null
        val task = TaskContext.begin(epoch)
        val first = AgentRuntime.beginShadowMeaning(
            task, TaskContext.Meaning(), TaskContext.Turn(turnId, TaskContext.Origin.USER_TURN)
        )
        if (first == null) {
            TaskContext.cancel(task)
            return null
        }
        ownedToken = first.token
        pending = Pending(first.token, nowMs, nowMs + WINDOW_MS)
        return first
    }
}
