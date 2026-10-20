package io.jarvis.mobile.lab.speech

import io.jarvis.mobile.voice.LabAudioOwnership

private class DiagnosticFake(
    val state: (SpeechCoordinator.Snapshot) -> Unit,
    val text: (Long, String) -> Unit,
    val generation: () -> Long,
    val allowed: () -> Boolean,
) : SpeechDiagnosticCycle {
    var starts = 0; var closes = 0; var lastRun = 0L
    override fun start(admitted: (Boolean) -> Unit) {
        starts++; lastRun = generation(); state(SpeechCoordinator.Snapshot(SpeechCoordinator.State.LISTENING, null)); admitted(true)
    }
    override fun stop() { state(SpeechCoordinator.Snapshot(SpeechCoordinator.State.STOPPING, null)) }
    override fun close() { closes++; state(SpeechCoordinator.Snapshot(SpeechCoordinator.State.STOPPING, null)) }
    fun idle() = state(SpeechCoordinator.Snapshot(SpeechCoordinator.State.IDLE, null))
    fun released() = state(SpeechCoordinator.Snapshot(SpeechCoordinator.State.CLOSED, null))
}

fun main() {
    var passed = 0
    fun test(name: String, block: () -> Unit) { block(); passed++; println("PASS $name") }
    class Fixture {
        val gate = LabAudioOwnership()
        val ports = ArrayList<DiagnosticFake>()
        var notifications = 0
        val session = SpeechDiagnosticSession(gate, { allowed, state, text, generation ->
            DiagnosticFake(state, text, generation, allowed).also { ports.add(it) }
        }, { notifications++ }, { it == "стоп" })
        fun ready() { session.environment(true, true, false) }
    }
    test("OFF creates no adapter; process resume cannot enable it") {
        val f = Fixture(); f.ready(); check(!f.session.snapshot().enabled && !f.session.start() && f.ports.isEmpty())
    }
    test("explicit enable reserves audio but does not start capture") {
        val f = Fixture(); f.ready(); check(f.session.enable()); check(f.ports.single().starts == 0 && f.gate.enterLegacy() == null)
        check(f.session.start()); check(!f.session.start() && f.ports.single().starts == 1)
    }
    test("STOP before first start stays idle without a fabricated release wait") {
        val f = Fixture(); f.ready(); check(f.session.enable()); f.session.stop(); f.session.stop()
        check(f.session.snapshot().state == SpeechCoordinator.State.IDLE && f.ports.single().starts == 0)
        check(f.session.start())
    }
    test("old audio owner blocks experiment without cancelling it") {
        val f = Fixture(); f.ready(); val old = checkNotNull(f.gate.enterLegacy())
        check(!f.session.enable() && f.ports.isEmpty() && old.mayUse())
    }
    test("STOP ignores old transcript and requires a new explicit start") {
        val f = Fixture(); f.ready(); check(f.session.enable() && f.session.start()); val p = f.ports.single(); val old = p.lastRun
        f.session.stop(); p.text(old, "устаревшее"); check(f.session.snapshot().text.isEmpty() && !p.allowed())
        check(!f.session.start()); p.idle(); check(p.starts == 1); check(f.session.start())
        p.text(old, "устаревшее"); check(f.session.snapshot().text.isEmpty())
        p.text(p.lastRun, "новое"); check(f.session.snapshot().text == "новое")
    }
    test("recognized STOP is control only and does not dispatch Android actions") {
        val f = Fixture(); f.ready(); check(f.session.enable() && f.session.start()); val p = f.ports.single()
        p.text(p.lastRun, "стоп"); check(f.session.snapshot().state == SpeechCoordinator.State.STOPPING && !p.allowed())
    }
    test("pause is OFF; native/TTS release is required before legacy admission") {
        val f = Fixture(); f.ready(); check(f.session.enable() && f.session.start()); val p = f.ports.single()
        f.session.environment(false, true, false); check(!f.session.snapshot().enabled && p.closes == 1 && !p.allowed())
        check(f.gate.enterLegacy() == null); f.ready(); check(!f.session.enable())
        p.released(); check(f.gate.enterLegacy() != null && !f.session.snapshot().enabled && p.starts == 1)
    }
    test("permission loss disables; grant does not restart") {
        val f = Fixture(); f.ready(); check(f.session.enable() && f.session.start()); val p = f.ports.single()
        f.session.environment(true, false, false); check(!p.allowed() && !f.session.snapshot().enabled)
        p.released(); f.ready(); check(!f.session.start() && p.starts == 1)
    }
    test("manual microphone mute disables every phase") {
        for (phase in listOf(SpeechCoordinator.State.LISTENING, SpeechCoordinator.State.PROCESSING, SpeechCoordinator.State.SPEAKING)) {
            val f = Fixture(); f.ready(); check(f.session.enable() && f.session.start()); val p = f.ports.single()
            p.state(SpeechCoordinator.Snapshot(phase, null)); f.session.environment(true, true, true)
            check(!p.allowed() && p.closes == 1 && !f.session.snapshot().enabled)
        }
    }
    test("destroy detaches UI while a late release still unlocks the gate") {
        val f = Fixture(); f.ready(); check(f.session.enable() && f.session.start()); val p = f.ports.single()
        f.session.close(); val before = f.notifications
        p.text(p.lastRun, "позднее"); p.released(); check(f.notifications == before && f.gate.enterLegacy() != null)
    }
    test("old CLOSED callback cannot release another enabled session") {
        val f = Fixture(); f.ready(); check(f.session.enable()); val old = f.ports.single()
        f.session.disable("тест"); old.released(); check(f.session.enable()); val current = f.ports.last()
        old.released(); check(f.gate.enterLegacy() == null && f.session.snapshot().enabled && current.starts == 0)
    }
    test("fresh process session is OFF even if previous instance was enabled") {
        val old = Fixture(); old.ready(); check(old.session.enable())
        val restarted = Fixture(); restarted.ready(); check(!restarted.session.snapshot().enabled && restarted.ports.isEmpty())
    }
    test("diagnostic responder is bounded, once-only and cancellable before start") {
        var generation = 1L; var texts = 0; var replies = 0
        val responder = DiagnosticSpeechResponder({ generation }) { _, text -> check(text.length <= 2000); texts++ }
        val cancelled = responder.create("не произносить"); cancelled.cancel {}; cancelled.start { error("cancelled") }
        val stale = responder.create("старое"); generation++; stale.start { error("stale") }
        val current = responder.create("а".repeat(5000))
        current.start { check(it.getOrThrow().length < 1100); replies++ }; current.start { error("duplicate") }
        check(texts == 1 && replies == 1)
    }
    test("STOP transcript invalidates responder before TTS reply") {
        var generation = 1L; var replies = 0
        val responder = DiagnosticSpeechResponder({ generation }) { _, _ -> generation++ }
        responder.create("стоп").start { replies++ }; check(replies == 0)
    }
    class Integrated {
        val gate = LabAudioOwnership()
        val queue = ArrayDeque<() -> Unit>()
        val dispatch = SpeechDispatch { queue.add(it) }
        lateinit var terminal: (String, PlaybackEnd) -> Unit
        lateinit var asrResult: (Result<String>) -> Unit
        var nativeRelease: (() -> Unit)? = null
        var plays = 0; var stops = 0; var utterance = ""
        val player = object : SpeechPlayback {
            override fun listen(listener: (String, PlaybackEnd) -> Unit) { terminal = listener }
            override fun play(utteranceId: String, text: String) { utterance = utteranceId; plays++ }
            override fun stop(utteranceId: String) { stops++ }
            override fun close() = Unit
        }
        val asr = object : SpeechAsr {
            override fun create() = object : SpeechTask<String> {
                override fun start(complete: (Result<String>) -> Unit) { asrResult = complete }
                override fun cancel(released: () -> Unit) { nativeRelease = released }
            }
            override fun close() = Unit
        }
        var stopAtProcessing = false
        lateinit var session: SpeechDiagnosticSession
        init {
            session = SpeechDiagnosticSession(gate, { _, state, text, generation ->
                val coordinator = SpeechCoordinator(asr, DiagnosticSpeechResponder(generation, text),
                    AcknowledgedSpeechTts(dispatch, player), enabled = true, onState = state)
                object : SpeechDiagnosticCycle {
                    override fun start(admitted: (Boolean) -> Unit) { admitted(coordinator.start()) }
                    override fun stop() { coordinator.stop() }
                    override fun close() { coordinator.close() }
                }
            }, { if (stopAtProcessing && it.state == SpeechCoordinator.State.PROCESSING) session.stop() }, { it == "стоп" })
            session.environment(true, true, false); check(session.enable() && session.start())
        }
        fun drain() { var n = 0; while (queue.isNotEmpty()) { check(++n < 100); queue.removeFirst()() } }
        fun decoded(value: String) { asrResult(Result.success(value)); check(plays == 0); checkNotNull(nativeRelease).invoke(); drain() }
    }
    test("real coordinator lifecycle close waits for ASR native release") {
        val f = Integrated(); f.session.environment(false, true, false)
        f.asrResult(Result.success("late")); check(f.gate.enterLegacy() == null && f.plays == 0)
        checkNotNull(f.nativeRelease).invoke(); f.drain()
        check(f.gate.enterLegacy() != null && !f.session.snapshot().enabled && f.session.snapshot().text.isEmpty())
    }
    test("real coordinator pause during TTS waits for matching utterance witness") {
        val f = Integrated(); f.decoded("проверка"); check(f.plays == 1)
        f.session.environment(false, true, false); f.drain(); check(f.stops == 1 && f.gate.enterLegacy() == null)
        f.terminal("foreign", PlaybackEnd.STOPPED); f.drain(); check(f.gate.enterLegacy() == null)
        f.terminal(f.utterance, PlaybackEnd.STOPPED); f.drain(); check(f.gate.enterLegacy() != null)
    }
    test("STOP at PROCESSING cannot dispatch a reply or repeat capture") {
        val f = Integrated(); f.stopAtProcessing = true; f.decoded("не выполнять")
        check(f.plays == 0 && f.session.snapshot().state == SpeechCoordinator.State.IDLE)
    }
    test("one completed cycle stays idle without automatic listening") {
        val f = Integrated(); f.decoded("проверка"); f.terminal(f.utterance, PlaybackEnd.DONE); f.drain()
        check(f.session.snapshot().state == SpeechCoordinator.State.IDLE && f.plays == 1)
        f.session.disable(); f.drain(); check(f.gate.enterLegacy() != null)
    }
    test("STOP after natural completion cannot wedge the next explicit cycle") {
        val f = Integrated(); f.decoded("проверка"); f.terminal(f.utterance, PlaybackEnd.DONE); f.drain()
        f.session.stop(); check(f.session.snapshot().state == SpeechCoordinator.State.IDLE)
        check(f.session.start()); f.session.disable(); checkNotNull(f.nativeRelease).invoke(); f.drain()
    }
    println("SPEECH DIAGNOSTIC SESSION: $passed/$passed PASS")
}
