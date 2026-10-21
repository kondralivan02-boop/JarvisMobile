package io.jarvis.mobile.lab.speech

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.jarvis.mobile.voice.LabAudioOwnership
import io.jarvis.mobile.voice.LabMicrophonePrivacyGate
import io.jarvis.mobile.voice.VoiceStopPhrases

/** Non-exported Lab-only, visible-Activity test. No service, auto-start or command execution. */
class SpeechDiagnosticActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var session: SpeechDiagnosticSession
    private lateinit var preferences: SharedPreferences
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var ttsDiagnostic: TextView
    private lateinit var enable: Button
    private lateinit var start: Button
    private lateinit var permission: Button
    private lateinit var mute: Button
    private var resumed = false
    private var destroyed = false
    private var receiverRegistered = false
    private val ttsIssueLines = ArrayList<String>()
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == LabMicrophonePrivacyGate.MUTED_KEY) main.post { refreshEnvironment() }
    }
    // Public APIs only. PackageManager's permission-change listener is a privileged
    // SystemApi. One foreground-only scheduled check covers revocation without it.
    private val environmentWatch = Runnable { refreshEnvironment() }
    private val muteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { refreshEnvironment() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (packageName != "io.jarvis.mobile.lab") { finish(); return }
        preferences = getSharedPreferences(LabMicrophonePrivacyGate.PREFERENCES, MODE_PRIVATE)
        session = createSession(applicationContext, { render(it) }, { code ->
            main.post {
                if (destroyed || !::ttsDiagnostic.isInitialized || code.length > 500) return@post
                if (ttsIssueLines.size < 6) ttsIssueLines.add(code)
                ttsDiagnostic.text = "TTS-диагностика:\n" + ttsIssueLines.joinToString("\n")
            }
        })
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * resources.displayMetrics.density).toInt(); setPadding(p, p, p, p)
        }
        fun label(value: String) = TextView(this).apply { text = value; textSize = 16f; isSaveEnabled = false; layout.addView(this) }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value; setOnClickListener { action() }; layout.addView(this)
        }
        label("Speech Engine E3.3 — отдельный тест").textSize = 22f
        label("Только слух и озвучивание. Android-команды не выполняются. Фраза остаётся на этом экране; файлы и отправка не используются. Выход выключает эксперимент.")
        status = label("OFF")
        transcript = label("")
        ttsDiagnostic = label("TTS-диагностика: нет событий")
        permission = button("Разрешить микрофон") { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 33) }
        enable = button("Включить эксперимент") { refreshEnvironment(); session.enable() }
        start = button("Запустить один цикл") {
            ttsIssueLines.clear()
            ttsDiagnostic.text = "TTS-диагностика: нет событий"
            refreshEnvironment(); session.start()
        }
        button("STOP — остановить цикл") { session.stop() }
        button("Выключить эксперимент") { session.disable() }
        mute = button("Выключить микрофон Jarvis") {
            val next = !preferences.getBoolean(LabMicrophonePrivacyGate.MUTED_KEY, false)
            if (!preferences.edit().putBoolean(LabMicrophonePrivacyGate.MUTED_KEY, next).commit()) {
                session.disable("OFF — не удалось сохранить mute")
            }
            refreshEnvironment()
        }
        button("Закрыть") { finish() }
        setContentView(ScrollView(this).apply { addView(layout) })
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        if (Build.VERSION.SDK_INT >= 29) {
            val filter = IntentFilter(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(muteReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(muteReceiver, filter)
            receiverRegistered = true
        }
        render(session.snapshot())
    }

    private fun refreshEnvironment() {
        if (destroyed || !::session.isInitialized || !::permission.isInitialized) return
        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val muted = preferences.getBoolean(LabMicrophonePrivacyGate.MUTED_KEY, false) ||
            getSystemService(AudioManager::class.java).isMicrophoneMute
        session.environment(resumed && hasWindowFocus(), granted, muted)
        permission.visibility = if (granted) View.GONE else View.VISIBLE
        mute.text = if (preferences.getBoolean(LabMicrophonePrivacyGate.MUTED_KEY, false)) "Включить микрофон Jarvis" else "Выключить микрофон Jarvis"
        render(session.snapshot())
    }

    private fun render(value: SpeechDiagnosticSession.View) {
        if (destroyed || !::status.isInitialized) return
        val phase = when (value.state) {
            SpeechCoordinator.State.LISTENING -> "Модель / прослушивание"
            SpeechCoordinator.State.PROCESSING -> "Диагностическая обработка"
            SpeechCoordinator.State.SPEAKING -> "Озвучивание"
            SpeechCoordinator.State.STOPPING -> "STOPPING — ждём release-witness"
            SpeechCoordinator.State.IDLE -> "Готов к одному явному запуску"
            else -> "OFF"
        }
        status.text = "$phase\n${value.note}\nЭксперимент: ${if (value.enabled) "ON" else "OFF"}"
        transcript.text = if (value.text.isBlank()) "Распознанный текст: —" else "Распознанный текст:\n${value.text}"
        enable.isEnabled = !value.enabled && value.state == null
        start.isEnabled = value.enabled && value.state == SpeechCoordinator.State.IDLE
        main.removeCallbacks(environmentWatch)
        if (value.enabled && resumed && !destroyed) main.postDelayed(environmentWatch, 250)
    }

    override fun onResume() { super.onResume(); resumed = true; refreshEnvironment() }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); refreshEnvironment() }
    override fun onPause() { resumed = false; refreshEnvironment(); super.onPause() }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults); refreshEnvironment()
    }
    override fun onDestroy() {
        destroyed = true
        if (::session.isInitialized) session.close()
        if (::preferences.isInitialized) preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        if (receiverRegistered) unregisterReceiver(muteReceiver)
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private fun createSession(
            app: Context,
            observer: (SpeechDiagnosticSession.View) -> Unit,
            onTtsIssue: (String) -> Unit,
        ) = SpeechDiagnosticSession(LabAudioOwnership.process, { allowed, state, text, generation ->
            LabSpeechCycleAdapter(app, DiagnosticSpeechResponder(generation, text),
                enabled = true, mayUseAudio = allowed, onState = state, onTtsIssue = onTtsIssue)
        }, observer, { VoiceStopPhrases.matches(it) })
    }
}
