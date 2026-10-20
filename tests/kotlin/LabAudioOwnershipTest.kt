package io.jarvis.mobile.voice

fun main() {
    var count = 0
    fun test(name: String, block: () -> Unit) { block(); count++; println("PASS $name") }
    test("experimental lease excludes all legacy owners and duplicate experiment") {
        val gate = LabAudioOwnership(); val exclusive = checkNotNull(gate.tryExperiment())
        check(gate.enterLegacy() == null && gate.tryExperiment() == null)
        exclusive.release(); check(gate.enterLegacy() != null)
    }
    test("idle legacy client must explicitly retire before experiment") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy())
        check(gate.tryExperiment() == null); check(old.quiescent())
        old.retire(); check(gate.tryExperiment() != null)
    }
    test("retirement waits for native worker witness") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy())
        old.awaitNativeRelease(); old.retire(); check(gate.tryExperiment() == null)
        old.nativeReleased(); check(gate.tryExperiment() != null)
    }
    test("stop return and unrelated TTS callback cannot release a legacy client") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy())
        old.ttsStarted("utterance"); old.retire(); check(gate.tryExperiment() == null)
        old.ttsReleased("wrong"); check(gate.tryExperiment() == null)
        old.ttsReleased("utterance"); check(gate.tryExperiment() != null)
    }
    test("cancelled recognizer remains reserved until its terminal callback") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy())
        old.recognitionStarted(); old.retire(); check(gate.tryExperiment() == null)
        old.recognitionFinished(); check(gate.tryExperiment() != null)
    }
    test("overlapping legacy recognition cannot fabricate quiescence") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy())
        old.recognitionStarted(); old.recognitionStarted(); old.recognitionFinished(); old.retire()
        check(gate.tryExperiment() == null)
    }
    test("duplicate old release cannot release a new experimental lease") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy()); old.retire()
        val first = checkNotNull(gate.tryExperiment()); first.release()
        val next = checkNotNull(gate.tryExperiment()); first.release(); old.retire()
        check(next.owned() && gate.enterLegacy() == null); next.release()
    }
    test("missing legacy TTS callbacks retain bounded fail-closed ownership") {
        val gate = LabAudioOwnership(); val old = checkNotNull(gate.enterLegacy())
        repeat(1000) { old.ttsStarted("id-$it") }
        old.retire(); repeat(1000) { old.ttsReleased("id-$it") }
        check(gate.tryExperiment() == null)
    }
    test("process-fresh state has no saved experimental enablement") {
        val previous = LabAudioOwnership(); checkNotNull(previous.tryExperiment())
        val restarted = LabAudioOwnership(); check(restarted.enterLegacy() != null)
    }
    println("LAB AUDIO OWNERSHIP: $count/$count PASS")
}
