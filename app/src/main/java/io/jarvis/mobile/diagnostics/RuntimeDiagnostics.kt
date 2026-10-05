package io.jarvis.mobile.diagnostics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.speech.SpeechRecognizer
import io.jarvis.mobile.BuildConfig
import io.jarvis.mobile.accessibility.JarvisAccessibilityService
import io.jarvis.mobile.notifications.JarvisNotificationListenerService
import io.jarvis.mobile.openai.OpenAiAuthManager
import io.jarvis.mobile.security.OwnerGate
import io.jarvis.mobile.vision.ScreenCaptureService
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Passive self-test. It never grants permissions or executes Android actions. */
class RuntimeDiagnostics(private val context: Context) {
    enum class Status { PASS, FAIL, BLOCKED, NOT_CONFIGURED }
    data class Result(val status: Status, val name: String, val detail: String)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun run(): String {
        val ownerGate = OwnerGate(context)
        val session = OpenAiAuthManager(context).existingSession()
        val results = mutableListOf<Result>()
        val speechAvailable = SpeechRecognizer.isRecognitionAvailable(context)

        results += permissionResult("RECORD_AUDIO", Manifest.permission.RECORD_AUDIO)
        results += Result(if (speechAvailable) Status.PASS else Status.FAIL, "SpeechRecognizer", if (speechAvailable) "available" else "unavailable")
        results += Result(if (JarvisAccessibilityService.instance != null) Status.PASS else Status.NOT_CONFIGURED, "JarvisAccessibilityService", if (JarvisAccessibilityService.instance != null) "connected" else "not connected/enabled")
        results += Result(if (JarvisNotificationListenerService.instance != null) Status.PASS else Status.NOT_CONFIGURED, "JarvisNotificationListenerService", if (JarvisNotificationListenerService.instance != null) "connected" else "not connected/enabled")
        results += Result(if (ScreenCaptureService.instance != null) Status.PASS else Status.BLOCKED, "ScreenCaptureService", if (ScreenCaptureService.instance != null) "active" else "requires current MediaProjection user consent")
        results += Result(if (session != null) Status.PASS else Status.NOT_CONFIGURED, "OpenAI", if (session != null) "saved session present" else "not connected")
        results += Result(if (ownerGate.mode == OwnerGate.Mode.LOCKED) Status.PASS else Status.BLOCKED, "OwnerGate", if (ownerGate.mode == OwnerGate.Mode.ENROLLMENT_ONLY) "ENROLLMENT_ONLY: Android actions intentionally blocked" else ownerGate.authorizationStatus(session))

        val noMatch = prefs.getLong(KEY_NO_MATCH, 0L)
        val successes = prefs.getLong(KEY_SUCCESS, 0L)
        val totalErrors = prefs.getLong(KEY_ERRORS, 0L)
        results += Result(if (successes + totalErrors > 0) Status.PASS else Status.NOT_CONFIGURED, "Voice telemetry", "success=$successes errors=$totalErrors ERROR_NO_MATCH(7)=$noMatch")

        val reportBody = buildReport(ownerGate, results)
        val storage = writeReport(reportBody)
        return buildReport(ownerGate, results + storage)
    }

    private fun buildReport(ownerGate: OwnerGate, results: List<Result>) = buildString {
        appendLine("JARVIS RUNTIME SELF-TEST")
        appendLine("timestamp=${timestamp()}")
        appendLine("app=${BuildConfig.VERSION_NAME}")
        appendLine("android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}")
        appendLine("security=${ownerGate.mode}")
        appendLine("NOTE: diagnostic is passive; it does not grant permissions or execute actions")
        appendLine()
        results.forEach { appendLine("${it.status} | ${it.name} | ${it.detail}") }
    }

    private fun writeReport(report: String): Result = runCatching {
        val dir = File(context.filesDir, "diagnostics")
        check(dir.exists() || dir.mkdirs()) { "cannot create diagnostics directory" }
        val file = File(dir, "jarvis_diagnostic_${fileTimestamp()}.txt")
        file.writeText(report)
        check(file.isFile && file.length() > 0L) { "report file is empty" }
        Result(Status.PASS, "Diagnostic storage", "report saved to internal diagnostics directory")
    }.getOrElse { error ->
        Result(Status.FAIL, "Diagnostic storage", error.message ?: error.javaClass.simpleName)
    }

    private fun permissionResult(label: String, permission: String): Result {
        val granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        return Result(if (granted) Status.PASS else Status.BLOCKED, label, if (granted) "granted" else "permission not granted")
    }

    fun recordVoiceError(error: Int) {
        val editor = prefs.edit().putLong(KEY_ERRORS, prefs.getLong(KEY_ERRORS, 0L) + 1L)
        if (error == SpeechRecognizer.ERROR_NO_MATCH) editor.putLong(KEY_NO_MATCH, prefs.getLong(KEY_NO_MATCH, 0L) + 1L)
        editor.apply()
    }

    fun recordVoiceSuccess() {
        prefs.edit().putLong(KEY_SUCCESS, prefs.getLong(KEY_SUCCESS, 0L) + 1L).apply()
    }

    private fun timestamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
    private fun fileTimestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    companion object {
        private const val PREFS = "jarvis_runtime_diagnostics"
        private const val KEY_ERRORS = "voice_errors"
        private const val KEY_NO_MATCH = "voice_no_match"
        private const val KEY_SUCCESS = "voice_success"
    }
}
