package io.jarvis.mobile.lab.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech

/** Runs the actual Android adapter against explicit API fakes; not Android runtime. */
fun main() {
    var passed = 0
    fun test(name: String, block: () -> Unit) { block(); println("PASS $name"); passed++ }
    fun checkFailure(reasons: List<String>, specific: String) {
        check(reasons.size == 3) { reasons }
        check(reasons[0] == "TTS_NO_OFFLINE_RU_VOICE") { reasons }
        check(reasons[1] == specific) { reasons }
        check(reasons[2].startsWith("TTS_VOICE_AUDIT ")) { reasons }
        check(!reasons[2].contains("com.")) { reasons[2] }
        check(!reasons.any { it.contains("network-ru") || it.contains("ru-online") || it.contains("hidden-name") }) { reasons }
    }
    test("native stop return is not a driver release event; matching onStop is") {
        val h = Handler(Looper.getMainLooper()); val c = Context(); val p = AndroidSpeechPlayback(c, h) { true }
        val events = ArrayList<Pair<String, PlaybackEnd>>(); p.listen { id, e -> events.add(id to e) }
        p.play("first", "тест"); val native = TextToSpeech.latest; native.init(0); h.drain()
        check(native.speaks == 1); p.stop("first"); h.drain(); check(events.isEmpty())
        native.listener.onStop("wrong", true); h.drain(); check(events.isEmpty())
        native.listener.onStop("first", true); h.drain(); check(events == listOf("first" to PlaybackEnd.STOPPED))
        check(c.audio.abandonCalls == 1); p.close()
    }
    test("cancel during initialization proves no submission and cannot resurrect speech") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }; val e = ArrayList<PlaybackEnd>()
        p.listen { _, end -> e.add(end) }; p.play("id", "тест"); val native = TextToSpeech.latest
        p.stop("id"); check(e == listOf(PlaybackEnd.STOPPED)); native.init(0); h.drain(); check(native.speaks == 0); p.close()
    }
    test("init timeout rejects unsubmitted speech without pretending playback stopped") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }; var e: PlaybackEnd? = null
        p.listen { _, end -> e = end }; p.play("id", "тест"); val native = TextToSpeech.latest
        h.fireTimeouts(); check(e == PlaybackEnd.REJECTED && native.speaks == 0); native.init(0); h.drain(); check(native.speaks == 0); p.close()
    }
    test("onError leaves focus and release pending until matching terminal event") {
        val h = Handler(Looper.getMainLooper()); val c = Context(); val p = AndroidSpeechPlayback(c, h) { true }; val e = ArrayList<PlaybackEnd>()
        p.listen { _, end -> e.add(end) }; p.play("id", "тест"); val n = TextToSpeech.latest; n.init(0); h.drain()
        n.listener.onError("id"); h.drain(); check(e == listOf(PlaybackEnd.ERROR) && c.audio.abandonCalls == 0)
        check(runCatching { p.close() }.isFailure)
        n.listener.onStop("id", true); h.drain(); check(e.last() == PlaybackEnd.STOPPED); p.close()
    }
    test("initialization exceptions reject instead of crashing Handler") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }; var e: PlaybackEnd? = null
        p.listen { _, end -> e = end }; p.play("id", "тест"); val n = TextToSpeech.latest; n.languageThrows = true
        n.init(0); h.drain(); check(e == PlaybackEnd.REJECTED && n.speaks == 0); p.close()
    }
    test("denied audio focus does not submit TTS") {
        val h = Handler(Looper.getMainLooper()); val c = Context(); c.audio.granted = false
        val p = AndroidSpeechPlayback(c, h) { true }; var e: PlaybackEnd? = null
        p.listen { _, end -> e = end }; p.play("id", "тест"); val n = TextToSpeech.latest; n.init(0); h.drain()
        check(e == PlaybackEnd.REJECTED && n.speaks == 0); p.close()
    }
    test("closed driver rejects future play and suppresses late initialization") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }; val e = ArrayList<PlaybackEnd>()
        p.listen { _, end -> e.add(end) }; p.play("id", "тест"); val n = TextToSpeech.latest; p.stop("id"); p.close()
        n.init(0); h.drain(); p.play("next", "тест"); check(n.speaks == 0 && n.shutdowns == 1 && e.last() == PlaybackEnd.REJECTED)
    }
    test("network-only Russian voice is rejected without submission") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }; var e: PlaybackEnd? = null
        p.listen { _, end -> e = end }; p.play("id", "тест"); val n = TextToSpeech.latest
        val network = android.speech.tts.Voice("network-ru", java.util.Locale.forLanguageTag("ru-RU"), true)
        n.setVoice(network); n.voices = setOf(network); n.init(0); h.drain()
        check(e == PlaybackEnd.REJECTED && n.speaks == 0); p.close()
    }
    test("old audio-focus callback cannot stop a new utterance") {
        val h = Handler(Looper.getMainLooper()); val c = Context(); val p = AndroidSpeechPlayback(c, h) { true }
        p.play("first", "тест"); val n = TextToSpeech.latest; n.init(0); h.drain()
        n.listener.onDone("first"); h.drain(); p.play("second", "тест")
        c.audio.requests[0].listener(-1); h.drain(); check(n.stops == 0) { "Stale focus event stopped the second utterance" }
        c.audio.requests[1].listener(-1); h.drain(); check(n.stops == 1)
        n.listener.onStop("second", true); h.drain(); p.close()
    }
    test("failed TTS initialization releases unsubmitted engine and permits explicit retry") {
        val h = Handler(Looper.getMainLooper())
        val reasons = ArrayList<String>()
        val events = ArrayList<Pair<String, PlaybackEnd>>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        p.listen { id, e -> events.add(id to e) }
        p.play("first", "тест")
        val failed = TextToSpeech.latest
        failed.init(TextToSpeech.ERROR); h.drain()
        check(reasons == listOf("TTS_ENGINE_INIT_FAILED"))
        check(events == listOf("first" to PlaybackEnd.REJECTED))
        check(failed.shutdowns == 1 && failed.speaks == 0)
        p.play("retry", "проверка")
        val next = TextToSpeech.latest
        check(next !== failed)
        next.init(TextToSpeech.SUCCESS); h.drain()
        check(next.speaks == 1)
        next.listener.onDone("retry"); h.drain()
        check(events.last() == ("retry" to PlaybackEnd.DONE))
        p.close()
    }
    test("network-only Russian voice emits a safe reason and is not used") {
        val h = Handler(Looper.getMainLooper())
        val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        var terminal: PlaybackEnd? = null
        p.listen { _, e -> terminal = e }
        p.play("id", "тест")
        val old = TextToSpeech.latest
        val network = android.speech.tts.Voice("network-ru", java.util.Locale.forLanguageTag("ru-RU"), true)
        old.setVoice(network); old.voices = setOf(network)
        old.init(TextToSpeech.SUCCESS); h.drain()
        checkFailure(reasons, "TTS_RU_NETWORK_ONLY")
        check(terminal == PlaybackEnd.REJECTED && old.speaks == 0 && old.shutdowns == 1)
        p.close()
    }
    test("denied focus emits specific reason, no playback and no false release witness") {
        val h = Handler(Looper.getMainLooper()); val c = Context(); c.audio.granted = false
        val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(c, h, { reasons.add(it) }) { true }
        var terminal: PlaybackEnd? = null
        p.listen { _, e -> terminal = e }
        p.play("id", "тест")
        val native = TextToSpeech.latest
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(reasons == listOf("TTS_AUDIO_FOCUS_DENIED"))
        check(terminal == PlaybackEnd.REJECTED && native.speaks == 0)
        p.close()
    }
    test("Samsung-style network-only voice is classified without playing audio") {
        val h = Handler(Looper.getMainLooper())
        val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        var end: PlaybackEnd? = null
        p.listen { _, e -> end = e }
        p.play("samsung", "тест")
        val native = TextToSpeech.latest
        val network = android.speech.tts.Voice("ru-online", java.util.Locale.forLanguageTag("ru-RU"), true)
        native.setVoice(network)
        native.voices = setOf(network)
        native.init(TextToSpeech.SUCCESS)
        h.drain()
        checkFailure(reasons, "TTS_RU_NETWORK_ONLY")
        check(end == PlaybackEnd.REJECTED && native.speaks == 0)
        p.close()
    }
    test("offline Russian voice absent from exposed inventory is distinguished") {
        val h = Handler(Looper.getMainLooper())
        val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        var end: PlaybackEnd? = null
        p.listen { _, e -> end = e }
        p.play("other", "тест")
        val native = TextToSpeech.latest
        val english = android.speech.tts.Voice("en-offline", java.util.Locale.US, false)
        native.setVoice(english)
        native.voices = setOf(english)
        native.init(TextToSpeech.SUCCESS)
        h.drain()
        checkFailure(reasons, "TTS_RU_OFFLINE_NOT_EXPOSED")
        check(end == PlaybackEnd.REJECTED && native.speaks == 0)
        p.close()
    }
    test("selector treats ISO3 rus and ru_RU language fields as Russian and still rejects network") {
        val rus = java.util.Locale("rus", "RUS")
        check(rus.language == "rus")
        check(rus.isO3Language == "rus")
        val proper = java.util.Locale.forLanguageTag("ru-RU")
        check(proper.language == "ru" && proper.isO3Language == "rus")
        check(java.util.Locale("ru_RU").language == "ru_ru")
        fun snap(name: String, locale: java.util.Locale, network: Boolean, features: Set<String> = emptySet(), quality: Int = 300) =
            VoiceSnapshot(name, locale.language, locale.country, locale.toLanguageTag(),
                runCatching { locale.isO3Language }.getOrNull(), network, features, quality, 300)
        val offlineRus = snap("hidden-name", rus, false)
        check(russianVoiceBlock(offlineRus) == null)
        check(selectOfflineRussianVoice(null, listOf(offlineRus)).voiceName == "hidden-name")
        check(russianVoiceBlock(snap("stuffed", java.util.Locale("ru_RU"), false)) == null)
        check(russianVoiceBlock(snap("net", proper, true)) == RussianVoiceBlock.NETWORK_REQUIRED)
        check(russianVoiceBlock(snap("missing", proper, false, setOf("notInstalled", "embeddedTts"))) == RussianVoiceBlock.NOT_INSTALLED)
        check(russianVoiceBlock(snap("cloud", proper, false, setOf("networkTts"))) == RussianVoiceBlock.NETWORK_REQUIRED)
        check(russianVoiceBlock(snap("local", proper, false, setOf("embeddedTts"))) == null)
        check(russianVoiceBlock(snap("en", java.util.Locale.US, false)) == RussianVoiceBlock.NOT_RUSSIAN)
        val choice = selectOfflineRussianVoice(
            snap("current-net", proper, true),
            listOf(snap("aaa", proper, false, quality = 100), snap("zzz", proper, false, quality = 500)),
        )
        check(choice.voiceName == "zzz")
        check(choice.audit.network == 1 && choice.audit.accepted == 2)
        val kept = selectOfflineRussianVoice(snap("current", proper, false, quality = 100), listOf(snap("better", proper, false, quality = 500)))
        check(kept.voiceName == "current")
        check(orderedEnginePackages("com.google.android.tts", listOf("com.samsung.SMT", "com.google.android.tts")) ==
            listOf("com.google.android.tts", "com.samsung.SMT"))
        check(orderedEnginePackages(null, emptyList()).isEmpty())
        val networkOnly = aggregateOfflineVoiceFailure(listOf(VoiceAudit(1, 1, 1, 0, 0, 0)), false)
        check(networkOnly == "TTS_RU_NETWORK_ONLY")
        check(aggregateOfflineVoiceFailure(listOf(VoiceAudit(1, 1, 0, 1, 0, 0)), false) == "TTS_RU_NOT_INSTALLED")
        check(aggregateOfflineVoiceFailure(listOf(VoiceAudit(null, 0, 0, 0, 0, 0)), false) == "TTS_VOICE_LIST_UNAVAILABLE")
        check(aggregateOfflineVoiceFailure(listOf(VoiceAudit(0, 0, 0, 0, 0, 0)), true) == "TTS_RU_LANGUAGE_UNAVAILABLE")
        val audit = voiceAuditIssue(listOf(voiceAuditFragment("com.samsung.SMT", VoiceAudit(2, 1, 1, 0, 1, 0))))
        check(audit == "TTS_VOICE_AUDIT samsung:v=2,ru=1,net=1,uninst=0,notru=1,ok=0")
        check(!audit.contains("com.") && !audit.contains("hidden-name"))
    }
    test("ISO3 rus offline voice is spoken") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }
        var end: PlaybackEnd? = null
        p.listen { _, e -> end = e }
        p.play("iso", "тест")
        val native = TextToSpeech.latest
        val rus = android.speech.tts.Voice("hidden-name", java.util.Locale("rus", "RUS"), false)
        native.setVoice(rus); native.voices = setOf(rus)
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(end == null && native.speaks == 1 && native.voice?.name == "hidden-name")
        native.listener.onDone("iso"); h.drain(); check(end == PlaybackEnd.DONE); p.close()
    }
    test("ru_RU language field offline voice is spoken") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }
        p.play("tag", "тест")
        val native = TextToSpeech.latest
        val stuffed = android.speech.tts.Voice("hidden-name", java.util.Locale("ru_RU"), false)
        native.setVoice(stuffed); native.voices = setOf(stuffed)
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(native.speaks == 1); native.listener.onDone("tag"); h.drain(); p.close()
    }
    test("not installed Russian voice is rejected without synthesis") {
        val h = Handler(Looper.getMainLooper()); val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        var end: PlaybackEnd? = null
        p.listen { _, e -> end = e }
        p.play("missing", "тест")
        val native = TextToSpeech.latest
        val missing = android.speech.tts.Voice("hidden-name", java.util.Locale.forLanguageTag("ru-RU"), false, setOf("notInstalled", "embeddedTts"))
        native.setVoice(missing); native.voices = setOf(missing)
        native.init(TextToSpeech.SUCCESS); h.drain()
        checkFailure(reasons, "TTS_RU_NOT_INSTALLED")
        check(end == PlaybackEnd.REJECTED && native.speaks == 0); p.close()
    }
    test("networkTts feature without embedded synthesis is rejected even if the flag is false") {
        val h = Handler(Looper.getMainLooper()); val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        p.play("cloud", "тест")
        val native = TextToSpeech.latest
        val cloud = android.speech.tts.Voice("hidden-name", java.util.Locale.forLanguageTag("ru-RU"), false, setOf("networkTts"))
        native.setVoice(cloud); native.voices = setOf(cloud)
        native.init(TextToSpeech.SUCCESS); h.drain()
        checkFailure(reasons, "TTS_RU_NETWORK_ONLY")
        check(native.speaks == 0); p.close()
    }
    test("embedded offline voice is chosen over a network current voice by quality") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }
        p.play("pick", "тест")
        val native = TextToSpeech.latest
        val network = android.speech.tts.Voice("hidden-name", java.util.Locale.forLanguageTag("ru-RU"), true, setOf("networkTts"))
        val low = android.speech.tts.Voice("aaa", java.util.Locale.forLanguageTag("ru-RU"), false, setOf("embeddedTts"), 100, 100)
        val high = android.speech.tts.Voice("zzz", java.util.Locale.forLanguageTag("ru-RU"), false, setOf("embeddedTts"), 500, 400)
        native.setVoice(network); native.voices = setOf(network, low, high)
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(native.voice?.name == "zzz" && native.speaks == 1)
        native.listener.onDone("pick"); h.drain(); p.close()
    }
    test("setLanguage failure still admits an installed offline ISO3 voice") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }
        p.play("lang", "тест")
        val native = TextToSpeech.latest
        native.languageResult = -1
        native.setVoice(android.speech.tts.Voice("en", java.util.Locale.US, false))
        native.voices = setOf(android.speech.tts.Voice("hidden-name", java.util.Locale("rus", "RUS"), false, setOf("embeddedTts")))
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(native.speaks == 1 && native.voice?.locale?.language == "rus")
        native.listener.onDone("lang"); h.drain(); p.close()
    }
    test("empty voice list is retried once and can then speak") {
        val h = Handler(Looper.getMainLooper()); val p = AndroidSpeechPlayback(Context(), h) { true }
        p.play("retry-list", "тест")
        val native = TextToSpeech.latest
        val offline = android.speech.tts.Voice("later", java.util.Locale.forLanguageTag("ru-RU"), false, setOf("embeddedTts"))
        var reads = 0
        native.setVoice(android.speech.tts.Voice("en", java.util.Locale.US, false))
        native.voicesOverride = { reads++; if (reads == 1) emptySet() else setOf(offline) }
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(native.speaks == 0)
        h.fireTimeouts()
        check(native.speaks == 1 && reads >= 2)
        native.listener.onDone("retry-list"); h.drain(); p.close()
    }
    test("null voice list stays unavailable after one retry") {
        val h = Handler(Looper.getMainLooper()); val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        var end: PlaybackEnd? = null
        p.listen { _, e -> end = e }
        p.play("none", "тест")
        val native = TextToSpeech.latest
        native.clearVoice(); native.voicesOverride = { null }
        native.init(TextToSpeech.SUCCESS); h.drain()
        check(end == null && native.speaks == 0)
        h.fireTimeouts()
        checkFailure(reasons, "TTS_VOICE_LIST_UNAVAILABLE")
        check(end == PlaybackEnd.REJECTED && native.speaks == 0); p.close()
    }
    test("default engine without offline Russian falls through to an installed offline engine") {
        TextToSpeech.clearPreparedEngines()
        val offline = android.speech.tts.Voice("local", java.util.Locale.forLanguageTag("ru-RU"), false, setOf("embeddedTts"))
        TextToSpeech.prepareEngine("com.google.android.tts", offline, setOf(offline))
        val h = Handler(Looper.getMainLooper()); val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        p.play("engines", "тест")
        val first = TextToSpeech.latest
        val network = android.speech.tts.Voice("hidden-name", java.util.Locale.forLanguageTag("ru-RU"), true, setOf("networkTts"))
        first.setVoice(network); first.voices = setOf(network)
        first.defaultEngine = "com.samsung.SMT"
        first.engines = listOf(TextToSpeech.EngineInfo("com.samsung.SMT"), TextToSpeech.EngineInfo("com.google.android.tts"))
        first.init(TextToSpeech.SUCCESS); h.drain()
        val second = TextToSpeech.latest
        check(second !== first && second.requestedEngine == "com.google.android.tts")
        check(first.shutdowns == 1 && first.speaks == 0 && second.speaks == 0)
        second.init(TextToSpeech.SUCCESS); h.drain()
        check(second.speaks == 1 && reasons.isEmpty())
        second.listener.onDone("engines"); h.drain(); p.close()
        TextToSpeech.clearPreparedEngines()
    }
    test("network-only engines are not used as a fallback") {
        TextToSpeech.clearPreparedEngines()
        val network = android.speech.tts.Voice("hidden-name", java.util.Locale.forLanguageTag("ru-RU"), true, setOf("networkTts"))
        TextToSpeech.prepareEngine("com.google.android.tts", network, setOf(network))
        val h = Handler(Looper.getMainLooper()); val reasons = ArrayList<String>()
        val p = AndroidSpeechPlayback(Context(), h, { reasons.add(it) }) { true }
        var end: PlaybackEnd? = null
        p.listen { _, e -> end = e }
        p.play("no-fallback", "тест")
        val first = TextToSpeech.latest
        first.setVoice(network); first.voices = setOf(network)
        first.defaultEngine = "com.samsung.SMT"
        first.engines = listOf(TextToSpeech.EngineInfo("com.samsung.SMT"), TextToSpeech.EngineInfo("com.google.android.tts"))
        first.init(TextToSpeech.SUCCESS); h.drain()
        val second = TextToSpeech.latest
        check(second !== first)
        second.init(TextToSpeech.SUCCESS); h.drain()
        check(end == PlaybackEnd.REJECTED && first.speaks == 0 && second.speaks == 0)
        check(reasons[0] == "TTS_NO_OFFLINE_RU_VOICE" && reasons[1] == "TTS_RU_NETWORK_ONLY")
        check(reasons.last().contains("samsung:") && reasons.last().contains("google:") && !reasons.last().contains("com."))
        p.close(); TextToSpeech.clearPreparedEngines()
    }
    println("ANDROID PLAYBACK HOST: $passed/$passed PASS; DEVICE NOT RUN")
}
