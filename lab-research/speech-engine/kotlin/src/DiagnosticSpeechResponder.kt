package io.jarvis.mobile.lab.speech

/** Bounded local echo for a user-consented diagnostic, never an Android-command router. */
class DiagnosticSpeechResponder(
    private val generation: () -> Long,
    private val transcript: (Long, String) -> Unit,
) : SpeechResponder {
    override fun create(transcript: String): SpeechTask<String> {
        val turn = generation()
        return object : SpeechTask<String> {
            private val cancelled = java.util.concurrent.atomic.AtomicBoolean()
            private val started = java.util.concurrent.atomic.AtomicBoolean()
            private var text = transcript.take(2000)
            override fun start(complete: (Result<String>) -> Unit) {
                if (!started.compareAndSet(false, true) || cancelled.get() || generation() != turn) return
                val value = text; text = ""
                transcript(turn, value)
                if (!cancelled.get() && generation() == turn) {
                    complete(Result.success("Диагностический тест. Распознано: ${value.take(1000)}. Команды не выполняются."))
                }
            }
            override fun cancel(released: () -> Unit) { cancelled.set(true); text = ""; released() }
        }
    }
    override fun close() = Unit
}
