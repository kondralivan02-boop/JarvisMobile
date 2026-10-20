package io.jarvis.mobile.lab.speech

import io.jarvis.mobile.voice.LabAudioOwnership
import java.util.concurrent.atomic.AtomicLong

/** Lifecycle/consent wrapper only; SpeechCoordinator remains the single phase owner. */
interface SpeechDiagnosticCycle : AutoCloseable { fun start(admitted: (Boolean) -> Unit = {}); fun stop() }

class SpeechDiagnosticSession(
    private val ownership: LabAudioOwnership,
    private val factory: (() -> Boolean, (SpeechCoordinator.Snapshot) -> Unit, (Long, String) -> Unit, () -> Long) -> SpeechDiagnosticCycle,
    private var observer: ((View) -> Unit)?,
    private val isStop: (String) -> Boolean = { false },
) : AutoCloseable {
    data class View(val enabled: Boolean, val state: SpeechCoordinator.State?, val text: String, val note: String)
    private val run = AtomicLong()
    @Volatile private var enabled = false
    @Volatile private var available = false
    @Volatile private var captureAllowed = false
    private var destroyed = false
    private var cycle: SpeechDiagnosticCycle? = null
    private var identity = 0L
    private var state: SpeechCoordinator.State? = null
    private var text = ""
    private var note = "OFF — включается только вручную"
    fun snapshot() = View(enabled, state, text, note)
    private fun publish() { observer?.invoke(snapshot()) }

    fun environment(visible: Boolean, microphoneGranted: Boolean, muted: Boolean) {
        available = visible && microphoneGranted && !muted && !destroyed
        if (!available && enabled) disable(when {
            !visible -> "OFF — экран не активен"
            !microphoneGranted -> "OFF — нет разрешения микрофона"
            else -> "OFF — микрофон выключен"
        })
    }

    fun enable(): Boolean {
        if (destroyed || !available || enabled || cycle != null) return false
        val lease = ownership.tryExperiment() ?: run { note = "BLOCKED — старый аудиоконтур ещё не освобождён"; publish(); return false }
        val id = ++identity
        enabled = true; captureAllowed = false; state = SpeechCoordinator.State.IDLE; text = ""
        note = "Включено вручную. Нажми «Запустить один цикл»"
        try {
            cycle = factory(
                { enabled && available && captureAllowed && lease.owned() },
                { value ->
                    if (value.state == SpeechCoordinator.State.CLOSED) lease.release()
                    if (id == identity && cycle != null) {
                        state = value.state
                        if (state == SpeechCoordinator.State.IDLE) captureAllowed = false
                        if (state == SpeechCoordinator.State.CLOSED) { cycle = null; state = null; enabled = false; captureAllowed = false }
                        if (value.failure != null) note =
                            if (state == SpeechCoordinator.State.STOPPING)
                                "Ошибка ${value.failure}; ожидание release-witness"
                            else "Ошибка ${value.failure}; цикл завершён"
                        if (!destroyed) publish()
                    }
                },
                { generation, value ->
                    if (!destroyed && enabled && available && captureAllowed && generation == run.get()) {
                        text = value.take(2000)
                        if (isStop(value)) stop() else publish()
                    }
                }, { run.get() },
            )
        } catch (_: Exception) {
            lease.release(); enabled = false; state = null; note = "BLOCKED — адаптер не создан"
            publish(); return false
        }
        publish(); return true
    }

    fun start(): Boolean {
        if (destroyed || !enabled || !available || state != SpeechCoordinator.State.IDLE) return false
        val current = cycle ?: return false
        val generation = run.incrementAndGet()
        captureAllowed = true; text = ""; state = SpeechCoordinator.State.LISTENING
        note = "Один цикл: модель / захват → текст → диагностический TTS"
        publish()
        current.start { admitted ->
            if (generation == run.get() && !admitted) { captureAllowed = false; state = SpeechCoordinator.State.IDLE; note = "BLOCKED — запуск отклонён"; publish() }
        }
        return true
    }

    fun stop() {
        run.incrementAndGet(); captureAllowed = false
        // Idle has no active task to acknowledge. The adapter may not even have
        // constructed a coordinator yet; do not invent an endless STOPPING state.
        if (state == SpeechCoordinator.State.IDLE) { note = "STOP — активного цикла нет"; publish(); return }
        if (cycle != null) { state = SpeechCoordinator.State.STOPPING; note = "STOP — ожидаем освобождение ASR/TTS"; publish(); cycle?.stop() }
    }

    fun disable(reason: String = "OFF — выключено вручную") {
        run.incrementAndGet(); captureAllowed = false; enabled = false; text = ""; note = reason
        if (cycle != null) { state = SpeechCoordinator.State.STOPPING; cycle?.close() } else state = null
        if (!destroyed) publish()
    }

    override fun close() { destroyed = true; available = false; observer = null; disable("OFF — экран закрыт") }
}
