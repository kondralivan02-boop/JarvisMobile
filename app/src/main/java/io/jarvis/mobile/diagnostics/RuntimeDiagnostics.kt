package io.jarvis.mobile.diagnostics

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Debug
import android.speech.SpeechRecognizer
import io.jarvis.mobile.BuildConfig
import io.jarvis.mobile.accessibility.JarvisAccessibilityService
import io.jarvis.mobile.agent.AgentExecutionGate
import io.jarvis.mobile.notifications.JarvisNotificationListenerService
import io.jarvis.mobile.openai.OpenAiAuthManager
import io.jarvis.mobile.security.OwnerGate
import io.jarvis.mobile.voice.VoiceForegroundService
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

        results += networkSnapshot()
        results += permissionResult("RECORD_AUDIO", Manifest.permission.RECORD_AUDIO)
        results += Result(if (speechAvailable) Status.PASS else Status.FAIL, "SpeechRecognizer", if (speechAvailable) "available" else "unavailable")
        results += Result(if (JarvisAccessibilityService.instance != null) Status.PASS else Status.NOT_CONFIGURED, "JarvisAccessibilityService", if (JarvisAccessibilityService.instance != null) "connected" else "not connected/enabled")
        results += Result(if (JarvisNotificationListenerService.instance != null) Status.PASS else Status.NOT_CONFIGURED, "JarvisNotificationListenerService", if (JarvisNotificationListenerService.instance != null) "connected" else "not connected/enabled")
        results += Result(if (ScreenCaptureService.instance != null) Status.PASS else Status.BLOCKED, "ScreenCaptureService", if (ScreenCaptureService.instance != null) "active" else "requires current MediaProjection user consent")
        val sessionExpired = session != null && session.expiresAtEpochSeconds <= System.currentTimeMillis() / 1000L
        results += Result(when {
            session == null -> Status.NOT_CONFIGURED
            sessionExpired -> Status.BLOCKED
            else -> Status.PASS
        }, "OpenAI", when {
            session == null -> "not connected"
            sessionExpired && !session.refreshToken.isNullOrBlank() -> "EXPIRED_REFRESH_AVAILABLE: no refresh attempted"
            sessionExpired -> "REAUTH_REQUIRED: manual ChatGPT sign-in required"
            else -> "saved session present"
        })
        val ownerStatus = runCatching { ownerGate.authorizationStatus(session) }
            .getOrDefault("CHECK_FAILED")
        results += Result(when (ownerStatus) {
            "AUTHORIZED" -> Status.PASS
            "CHECK_FAILED" -> Status.FAIL
            else -> Status.BLOCKED
        }, "OwnerGate", if (ownerGate.mode == OwnerGate.Mode.ENROLLMENT_ONLY) "ENROLLMENT_ONLY: Android actions intentionally blocked" else ownerStatus)

        val (noMatch, successes, totalErrors) = synchronized(VOICE_LOCK) {
            Triple(prefs.getLong(KEY_NO_MATCH, 0L), prefs.getLong(KEY_SUCCESS, 0L), prefs.getLong(KEY_ERRORS, 0L))
        }
        results += Result(if (successes + totalErrors > 0) Status.PASS else Status.NOT_CONFIGURED, "Voice telemetry", "success=$successes errors=$totalErrors ERROR_NO_MATCH(7)=$noMatch")
        results += Result(
            Status.PASS,
            "Voice mode",
            "running=" + VoiceForegroundService.serviceRunning
        )

        val openAiMetrics =
            OpenAiCommandMetrics.snapshot()
        results += Result(
            if (openAiMetrics.commands > 0L) {
                Status.PASS
            } else {
                Status.NOT_CONFIGURED
            },
            "OpenAI telemetry",
            "commands=" + openAiMetrics.commands +
                " last_requests=" +
                openAiMetrics.lastRequests +
                " max_requests=" +
                openAiMetrics.maxRequests +
                " rate_limits_429=" +
                openAiMetrics.rateLimits429
        )

        val activityManager =
            context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo().also {
            activityManager.getMemoryInfo(it)
        }
        val runtime = Runtime.getRuntime()
        val heapUsedBytes =
            (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val processPssKb = Debug.getPss().toLong().coerceAtLeast(0L)

        results += Result(
            Status.PASS,
            "Runtime load",
            "process_pss_mb=" + mbFromKb(processPssKb) +
                " heap_used_mb=" + mbFromBytes(heapUsedBytes) +
                " system_avail_mb=" + mbFromBytes(memoryInfo.availMem) +
                " low_memory=" + memoryInfo.lowMemory +
                " agent_busy=" + AgentExecutionGate.isBusy()
        )

        val reportBody = buildReport(ownerGate, results)
        val storage = writeReport(reportBody)
        return buildReport(ownerGate, results + storage)
    }

    private fun buildReport(ownerGate: OwnerGate, results: List<Result>) = buildString {
        appendLine("JARVIS RUNTIME SELF-TEST")
        appendLine("timestamp=${timestamp()}")
        appendLine("app=${BuildConfig.VERSION_NAME}")
        appendLine("build=${BuildConfig.BUILD_REF}")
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
    }.getOrElse {
        Result(Status.FAIL, "Diagnostic storage", "cannot write internal diagnostic report")
    }

    /** Snapshot of the default network only. Never opens sockets or changes routing. */
    private fun networkSnapshot(): Result = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = manager?.activeNetwork
        val capabilities = if (manager != null && network != null) {
            manager.getNetworkCapabilities(network)
        } else null
        if (capabilities == null) {
            Result(Status.NOT_CONFIGURED, "Network snapshot", "no active network or capabilities")
        } else {
            val transports = listOfNotNull(
                "VPN".takeIf { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) },
                "WIFI".takeIf { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) },
                "CELLULAR".takeIf { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) },
                "ETHERNET".takeIf { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) }
            ).ifEmpty { listOf("OTHER") }.joinToString("+")
            val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val metered = manager!!.isActiveNetworkMetered
            Result(
                if (internet && validated) Status.PASS else Status.BLOCKED,
                "Network snapshot",
                "transport=$transports internet=$internet validated=$validated metered=$metered"
            )
        }
    }.getOrElse { error ->
        Result(Status.NOT_CONFIGURED, "Network snapshot", "unavailable: ${error.javaClass.simpleName}")
    }

    private fun permissionResult(label: String, permission: String): Result {
        val granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        return Result(if (granted) Status.PASS else Status.BLOCKED, label, if (granted) "granted" else "permission not granted")
    }

    fun recordVoiceError(error: Int) = synchronized(VOICE_LOCK) {
        val editor = prefs.edit().putLong(KEY_ERRORS, prefs.getLong(KEY_ERRORS, 0L) + 1L)
        if (error == SpeechRecognizer.ERROR_NO_MATCH) editor.putLong(KEY_NO_MATCH, prefs.getLong(KEY_NO_MATCH, 0L) + 1L)
        editor.apply()
    }

    fun recordVoiceSuccess() = synchronized(VOICE_LOCK) {
        prefs.edit().putLong(KEY_SUCCESS, prefs.getLong(KEY_SUCCESS, 0L) + 1L).apply()
    }

    private fun mbFromBytes(bytes: Long): Long =
        bytes / (1024L * 1024L)

    private fun mbFromKb(kb: Long): Long =
        kb / 1024L

    private fun timestamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
    private fun fileTimestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    companion object {
        private val VOICE_LOCK = Any()
        private const val PREFS = "jarvis_runtime_diagnostics"
        private const val KEY_ERRORS = "voice_errors"
        private const val KEY_NO_MATCH = "voice_no_match"
        private const val KEY_SUCCESS = "voice_success"
    }
}
