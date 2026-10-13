package io.jarvis.cell.runtimegate

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Process-scoped test coordinator; retains no Activity and allows only one run. */
private object GateRun {
    @Volatile var running = false
        private set
    @Volatile var result: String? = null
        private set
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS,
        LinkedBlockingQueue(1)).apply { allowCoreThreadTimeOut(true) }

    @Synchronized fun start(context: Context): Boolean {
        if (running) return false
        val app = context.applicationContext
        running = true
        try { worker.execute {
            try {
                val report = CellRuntimeSuite(app).run()
                val status = if (report.failed == 0 && report.passed == 7) "PASS" else "FAIL"
                val text = "CELL-05.9 Android runtime gate\n" +
                    "Статус: $status; PASS=${report.passed}; FAIL=${report.failed}\n" +
                    "UTC: ${Instant.now()}\nAndroid API: ${Build.VERSION.SDK_INT}\n" +
                    "CELL: a0f809afad99e8a3098df7eda86985d0afedca03\n" +
                    "Сборка: ${BuildConfig.GATE_BUILD_REF}\n" +
                    "Тестовое приложение: ${app.packageName}\n\n" + report.text +
                    "\nПроверены только тестовые файлы и ключи этого приложения.\n" +
                    "Production Jarvis, A52 voice/actions и интеграция Lab не проверялись.\n"
                result = text
                try {
                    android.util.AtomicFile(java.io.File(app.filesDir, "runtime-report.txt")).let { file ->
                        val stream = file.startWrite()
                        try { stream.write(text.toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
                        catch (error: Exception) { file.failWrite(stream); throw error }
                    }
                } catch (_: Exception) {
                    result = text + "\nFAIL: локальное сохранение отчёта; можно экспортировать текущий текст.\n"
                }
            } catch (error: Throwable) {
                result = "Статус: FAIL\nОшибка тестового запуска: ${error.javaClass.simpleName}\n"
            } finally { running = false }
        } } catch (error: RuntimeException) {
            result = "Статус: FAIL\nОшибка запуска worker: ${error.javaClass.simpleName}\n"
            running = false
            return false
        }
        return true
    }
}

class RuntimeGateActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var run: Button
    private lateinit var save: Button
    private lateinit var status: TextView
    private lateinit var report: TextView
    private var exportText: String? = null
    private val refresh = object : Runnable {
        override fun run() {
            render()
            if (GateRun.running) handler.postDelayed(this, 200)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_runtime_gate)
        run = findViewById(R.id.run_test)
        save = findViewById(R.id.save_report)
        status = findViewById(R.id.status)
        report = findViewById(R.id.report)
        exportText = state?.getString("export_text")
        run.setOnClickListener {
            GateRun.start(applicationContext)
            handler.removeCallbacks(refresh)
            handler.post(refresh)
        }
        save.setOnClickListener {
            exportText = report.text.toString()
            try {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, "CELL-runtime-report.txt")
                }, 1)
            } catch (_: Exception) { toast("Системное сохранение недоступно") }
        }
    }

    override fun onResume() { super.onResume(); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onSaveInstanceState(out: Bundle) {
        out.putString("export_text", exportText)
        super.onSaveInstanceState(out)
    }

    private fun render() {
        val text = GateRun.result ?: runCatching {
            java.io.File(filesDir, "runtime-report.txt").takeIf { it.isFile }?.readText()
        }.getOrNull()
        run.isEnabled = !GateRun.running
        save.isEnabled = !GateRun.running && text != null
        status.text = when {
            GateRun.running -> "Выполняется…"
            text == null -> "NOT RUN — тест ещё не запускался"
            text.contains("FAIL:") || text.contains("Статус: FAIL") -> "FAIL — см. отчёт"
            else -> "PASS — см. отчёт и дату запуска"
        }
        report.text = text ?: "После запуска здесь появятся результаты семи проверок."
    }

    @Deprecated("Android legacy callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val text = exportText
        val uri = data?.data
        if (requestCode == 1 && resultCode == RESULT_OK && text != null && uri != null) {
            try {
                contentResolver.openOutputStream(uri, "wt").use { stream ->
                    requireNotNull(stream).write(text.toByteArray(Charsets.UTF_8))
                }
                toast("Отчёт сохранён")
            } catch (_: Exception) { toast("Не удалось сохранить отчёт") }
        }
        exportText = null
    }
    private fun toast(text: String) { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }
}
