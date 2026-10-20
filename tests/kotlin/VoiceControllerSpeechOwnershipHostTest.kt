package io.jarvis.mobile.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech

fun main() {
    var passed = 0
    fun test(name: String, block: () -> Unit) { block(); passed++; println("PASS $name") }
    test("idle retirement excludes old capture and TTS while experiment owns audio") {
        val c = VoiceController(Context(), {}, {}); val n = SpeechRecognizer.latest; val t = TextToSpeech.latest
        t.init(0); check(c.retireForLabSpeechDiagnostic()); val lease = checkNotNull(LabAudioOwnership.process.tryExperiment())
        c.listen(); c.speak("тест"); check(n.starts == 0 && t.speaks == 0)
        lease.release(); check(n.starts == 0)
        c.listen(); check(n.starts == 1); c.onError(7); c.destroy()
    }
    test("ordinary OFF path still delivers exactly one nonblank final") {
        var texts = 0; val c = VoiceController(Context(), { check(it == "тест"); texts++ }, {})
        c.listen(); c.onResults(Bundle().apply { putStringArrayList("results", arrayListOf(" тест ")) })
        c.onResults(Bundle().apply { putStringArrayList("results", arrayListOf("дубликат")) })
        check(texts == 1); check(c.retireForLabSpeechDiagnostic()); c.destroy()
    }
    test("cancel return does not make active system STT quiescent") {
        val c = VoiceController(Context(), {}, {}); c.listen(); c.cancelListening()
        check(!c.retireForLabSpeechDiagnostic() && LabAudioOwnership.process.tryExperiment() == null)
        c.onError(5); check(c.retireForLabSpeechDiagnostic()); c.destroy()
    }
    test("legacy TTS error or foreign ID cannot free its ownership") {
        val c = VoiceController(Context(), {}, {}); val t = TextToSpeech.latest
        t.init(0); c.speak("тест"); val id = t.id
        t.listener.onError(id); Handler.latest.drain(); check(!c.retireForLabSpeechDiagnostic())
        t.listener.onStop("foreign", true); Handler.latest.drain(); check(!c.retireForLabSpeechDiagnostic())
        t.listener.onStop(id, true); Handler.latest.drain(); check(c.retireForLabSpeechDiagnostic()); c.destroy()
    }
    test("retirement removes NO_MATCH retry before experiment starts") {
        val c = VoiceController(Context(), {}, {}); val n = SpeechRecognizer.latest
        c.listen(); c.onError(7); check(c.retireForLabSpeechDiagnostic())
        val lease = checkNotNull(LabAudioOwnership.process.tryExperiment()); Handler.latest.fireTimeouts()
        check(n.starts == 1); lease.release(); c.destroy()
    }
    test("destroyed old TTS holds ownership until its real terminal callback") {
        val c = VoiceController(Context(), {}, {}); val t = TextToSpeech.latest
        t.init(0); c.speak("тест"); c.destroy(); check(LabAudioOwnership.process.tryExperiment() == null)
        t.listener.onStop(t.id, true); Handler.latest.drain(); checkNotNull(LabAudioOwnership.process.tryExperiment()).release()
    }
    test("late initialization cannot resurrect retired pending speech") {
        val c = VoiceController(Context(), {}, {}); val t = TextToSpeech.latest
        c.speak("тест"); check(!c.retireForLabSpeechDiagnostic()); c.cancelListening(); check(c.retireForLabSpeechDiagnostic())
        val lease = checkNotNull(LabAudioOwnership.process.tryExperiment()); t.init(0); Handler.latest.drain()
        check(t.speaks == 0); lease.release(); c.destroy()
    }
    test("non-Lab VoiceController keeps existing path independent of Lab gate") {
        val lease = checkNotNull(LabAudioOwnership.process.tryExperiment())
        val c = VoiceController(Context().also { it.packageName = "io.jarvis.mobile" }, {}, {})
        c.listen(); check(SpeechRecognizer.latest.starts == 1); c.onError(5); c.destroy(); lease.release()
    }
    println("VOICE CONTROLLER OWNERSHIP HOST: $passed/$passed PASS; DEVICE NOT RUN")
}
