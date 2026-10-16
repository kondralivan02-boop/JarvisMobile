#!/usr/bin/env python3
"""Execute real recognition callbacks with a fake clock/Handler; not Android runtime."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
VOICE = ROOT / "app/src/main/java/io/jarvis/mobile/voice"


def callback(source, signature):
    start = source.index(signature)
    body = source.index(")", start) + 1
    if source[body:].lstrip().startswith("= Unit"):
        return source[start:source.index("\n", body)]
    opening = source.index("{", body)
    depth = 1
    end = opening + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


controller = (VOICE / "VoiceController.kt").read_text()
service = (VOICE / "VoiceForegroundService.kt").read_text()
main = (ROOT / "app/src/main/java/io/jarvis/mobile/MainActivity.kt").read_text()
diagnostics = (ROOT / "app/src/main/java/io/jarvis/mobile/diagnostics/RuntimeDiagnostics.kt").read_text()
assert 'append("VOICE: $status")' not in main
assert 'voiceStatus?.text = clean' in main
assert 'if (error == SpeechRecognizer.ERROR_NO_MATCH)' in diagnostics
assert 'KEY_ERRORS' in diagnostics and 'KEY_NO_MATCH' in diagnostics and 'KEY_SUCCESS' in diagnostics
for source in (controller, service):
    assert '"ru-RU"' in source
    partial = callback(source, "override fun onPartialResults(")
    assert partial.endswith("= Unit"), "Partial recognition must not publish or execute"
    intent = source[source.index("val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)"):]
    assert "RecognizerIntent.EXTRA_PARTIAL_RESULTS" in intent and "false" in intent

COMMON = r'''
import android.os.Bundle
import java.util.concurrent.atomic.AtomicBoolean
interface Callbacks {
    fun onResults(results: Bundle?)
    fun onPartialResults(partialResults: Bundle?)
    fun onError(error: Int)
}
object SpeechRecognizer {
    const val RESULTS_RECOGNITION = "results"
    const val ERROR_NETWORK_TIMEOUT=1; const val ERROR_NETWORK=2
    const val ERROR_AUDIO=3; const val ERROR_SERVER=4; const val ERROR_CLIENT=5
    const val ERROR_SPEECH_TIMEOUT=6; const val ERROR_NO_MATCH=7
    const val ERROR_RECOGNIZER_BUSY=8; const val ERROR_INSUFFICIENT_PERMISSIONS=9
    const val ERROR_TOO_MANY_REQUESTS=10; const val ERROR_LANGUAGE_NOT_SUPPORTED=12
    const val ERROR_LANGUAGE_UNAVAILABLE=13
}
object Build { object VERSION { const val SDK_INT=34 } }
object SystemClock { var now=0L; fun elapsedRealtime()=now }
object Looper { fun myLooper()=this; fun getMainLooper()=this }
object VoiceStopPhrases { fun matches(text: String)=text == "synthetic-stop" }
class Diagnostics {
    var success=0; val errors=mutableListOf<Int>()
    fun recordVoiceSuccess() { success++ }
    fun recordVoiceError(error: Int) { errors+=error }
}
class FakeHandler {
    val pending=mutableListOf<Pair<Runnable, Long>>()
    fun removeCallbacks(task: Runnable) { pending.removeAll { it.first === task } }
    fun postDelayed(task: Runnable, delay: Long) { pending+=task to delay }
    fun post(task: () -> Unit) { task() }
    fun next() { val task=pending.removeAt(0).first; task.run() }
    fun delay():Long { check(pending.size==1); return pending.single().second }
}
'''


def fixture(name, source):
    fields = r'''
    val diagnostics=Diagnostics(); val mainHandler=FakeHandler()
    var recognitionActive=true; var consecutiveNoMatch=0
    val texts=mutableListOf<String>(); val statuses=mutableListOf<String>()
'''
    if name == "Controller":
        fields += r'''
    var destroyed=false
    val retryListening=Runnable { recognitionActive=true }
    fun onText(text:String) { texts+=text }
    fun onStatus(status:String) { statuses+=status }
'''
    else:
        fields += r'''
    var running=true; var recognitionCooldownUntilMs=0L; var noMatchRetryUntilMs=0L
    var usingOnDeviceRecognizer=false; val processing=AtomicBoolean(false)
    var awaitingCommand=false; var commandDeadlineMs=0L
    var activeUtteranceId:String?=null; var pendingSpeech:String?=null
    val listenRunnable=Runnable { recognitionActive=true }
    var stops=0
    fun cancelCurrentCommand() { stops++ }
    fun handleRecognizedText(text:String) { texts+=text }
    fun updateNotification(text:String) { statuses+=text }
    fun switchToSystemRecognizer() { error("unexpected language fallback") }
'''
        fields += callback(source, "private fun scheduleListen(").replace("private fun", "fun", 1)
    methods = "\n".join(callback(source, signature) for signature in (
        "override fun onResults(", "override fun onPartialResults(", "override fun onError(error: Int)"))
    return f"class {name} : Callbacks {{\n{fields}\n{methods}\n}}"


TESTS = r'''
fun main() {
    var passed=0; var failed=0
    fun test(name:String, run:()->Unit) {
        SystemClock.now=0
        try { run(); passed++; println("PASS: $name") }
        catch (e:Throwable) { failed++; println("FAIL: $name (${e.javaClass.simpleName})") }
    }
    fun bundle(text:String)=Bundle(arrayListOf(text))
    for (foreground in listOf(false,true)) {
        val label=if(foreground) "foreground" else "one-shot"
        test("$label ignores empty/incremental partial results") {
            val c:Callbacks=if(foreground) Foreground() else Controller()
            for (s in listOf("", " ", "1", "1 2", "1 2 3")) c.onPartialResults(bundle(s))
            if(c is Foreground) check(c.texts.isEmpty() && c.diagnostics.success==0)
            if(c is Controller) check(c.texts.isEmpty() && c.diagnostics.success==0)
        }
        test("$label ignores null and blank finals") {
            for (result in listOf(null,bundle(""),bundle("  "))) {
                val c:Callbacks=if(foreground) Foreground() else Controller(); c.onResults(result)
                if(c is Foreground) check(c.texts.isEmpty() && c.diagnostics.success==0)
                if(c is Controller) check(c.texts.isEmpty() && c.diagnostics.success==0)
            }
        }
        test("$label trims and dispatches final exactly once and resets streak") {
            val c:Callbacks=if(foreground) Foreground() else Controller()
            if(c is Foreground) c.consecutiveNoMatch=3
            if(c is Controller) c.consecutiveNoMatch=3
            c.onResults(bundle("  synthetic-command  ")); c.onResults(bundle("synthetic-command"))
            if(c is Foreground) check(c.texts==listOf("synthetic-command") && c.diagnostics.success==1 && c.consecutiveNoMatch==0)
            if(c is Controller) check(c.texts==listOf("synthetic-command") && c.diagnostics.success==1 && c.consecutiveNoMatch==0)
        }
        test("$label preserves real error codes and NO_MATCH telemetry") {
            for (error in listOf(1,2,3,4,5,7,8,9)) {
                val c:Callbacks=if(foreground) Foreground() else Controller(); c.onError(error)
                if(c is Foreground) {
                    check(c.diagnostics.errors==listOf(error) && c.texts.isEmpty())
                    if(error!=7) check(c.statuses.isNotEmpty()) else check(c.statuses.isEmpty())
                }
                if(c is Controller) {
                    check(c.diagnostics.errors==listOf(error) && c.texts.isEmpty())
                    if(error!=7) check(c.statuses.isNotEmpty()) else check(c.statuses.isEmpty())
                }
            }
        }
    }
    test("one-shot retries 750/1500/2500 then stops on fourth miss") {
        val c=Controller()
        for (delay in listOf(750L,1500L,2500L)) {
            c.onError(7); check(c.mainHandler.delay()==delay); c.mainHandler.next()
        }
        c.onError(7); check(c.mainHandler.pending.isEmpty())
    }
    for (mode in listOf("idle","wake-window","processing")) test("NO_MATCH $mode uses 750/1500/2500/2500") {
        val c=Foreground(); c.processing.set(mode=="processing")
        c.awaitingCommand=mode=="wake-window"; c.commandDeadlineMs=System.currentTimeMillis()+100_000L
        for (delay in listOf(750L,1500L,2500L,2500L)) {
            c.onError(7);check(c.mainHandler.delay()==delay);c.mainHandler.next()
        }
        check(c.diagnostics.errors==listOf(7,7,7,7))
        if(mode=="wake-window") check(c.awaitingCommand)
    }
    test("another scheduler request cannot shorten NO_MATCH backoff") {
        val c=Foreground();c.onError(7);SystemClock.now=100;c.scheduleListen(10)
        check(c.mainHandler.delay()==650L)
    }
    test("successful final clears pending NO_MATCH deadline") {
        val c=Foreground();c.noMatchRetryUntilMs=2500;c.onResults(bundle("synthetic-command"))
        c.scheduleListen(100);check(c.mainHandler.delay()==100L)
    }
    test("rate limit cooldown survives processing and quick restart requests") {
        val c=Foreground();c.processing.set(true);c.onError(10);c.scheduleListen(10)
        check(c.mainHandler.delay()==5000L)
    }
    test("STOP retains priority while processing") {
        val c=Foreground();c.processing.set(true);c.onResults(bundle("synthetic-stop"))
        check(c.stops==1 && c.texts.isEmpty() && c.diagnostics.success==1)
    }
    test("pending TTS does not start competing recognizer") {
        val c=Foreground();c.pendingSpeech="synthetic";c.scheduleListen(100)
        check(c.mainHandler.pending.isEmpty())
    }
    println("VOICE CALLBACK HOST: PASS=$passed FAIL=$failed; Android runtime NOT RUN")
    check(failed==0)
}
'''

compiler = shutil.which("kotlinc")
assert compiler and shutil.which("java"), "kotlinc and java are required (no simulated PASS)"
with tempfile.TemporaryDirectory(prefix="jarvis-voice-callback-") as directory:
    work = Path(directory)
    (work / "Bundle.kt").write_text("package android.os\nclass Bundle(val values:ArrayList<String>) { fun getStringArrayList(key:String)=values }\n")
    (work / "Test.kt").write_text(COMMON + fixture("Controller",controller) + fixture("Foreground",service) + TESTS)
    jar = work / "tests.jar"
    subprocess.run([compiler,str(work/"Bundle.kt"),str(work/"Test.kt"),"-nowarn","-include-runtime","-d",str(jar)],check=True)
    subprocess.run(["java","-jar",str(jar)],check=True)
