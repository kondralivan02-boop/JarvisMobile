package io.jarvis.cell.adaptergate

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private object Work {
    @Volatile var running = false
    @Volatile var text: String? = null
    private val executor = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, LinkedBlockingQueue(1))
        .apply { allowCoreThreadTimeOut(true) }
    @Synchronized fun start(context: android.content.Context, action: String) {
        if (running) return
        val app = context.applicationContext
        running = true
        try { executor.execute {
            try {
                val checks = AndroidAdapterChecks(app)
                val result = when (action) {
                    "prepare" -> checks.prepareRecovery()
                    "interrupt" -> checks.prepareRecovery(interrupted = true)
                    "verify" -> checks.verifyRecovery()
                    "clear" -> checks.clearRecovery()
                    else -> checks.run()
                }
                val report = "CELL-06.5 Process Death / Recovery Gate\nUTC: ${Instant.now()}\n" +
                    "Android API: ${android.os.Build.VERSION.SDK_INT}\n" +
                    "Сборка: ${BuildConfig.GATE_BUILD_REF}\nФаза: $action\n\n$result" +
                    "\nТолько собственные тестовые ключи/файлы. Production Jarvis не подключён.\n"
                text = report
                val file = android.util.AtomicFile(java.io.File(app.filesDir, "adapter-report.txt"))
                val out = file.startWrite()
                try { out.write(report.toByteArray()); file.finishWrite(out) }
                catch (error: Exception) { file.failWrite(out); throw error }
            } catch (error: Throwable) { text = "Статус: FAIL [${error.javaClass.simpleName}]\n" }
            finally { running = false }
        } } catch (error: RuntimeException) {
            running = false; text = "Статус: FAIL — worker [${error.javaClass.simpleName}]\n"
        }
    }
}

class AdapterGateActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private val buttons = mutableListOf<Button>()
    private var exporting: String? = null
    private val update = object : Runnable {
        override fun run() {
            val text = Work.text ?: runCatching {
                java.io.File(filesDir, "adapter-report.txt").takeIf { it.isFile }?.readText()
            }.getOrNull()
            status.text = if (Work.running) "Выполняется…" else text ?: "NOT RUN — выберите сценарий."
            buttons.forEach { it.isEnabled = !Work.running }
            if (Work.running) handler.postDelayed(this, 200)
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        exporting = state?.getString("export")
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24); fitsSystemWindows = true
        }
        layout.addView(TextView(this).apply { text = "CELL-06.5 — Process Recovery Gate"; textSize = 22f })
        layout.addView(TextView(this).apply { text = "Версия ${BuildConfig.VERSION_NAME}" })
        fun section(title: String) {
            layout.addView(TextView(this).apply { text = title; textSize = 18f; setPadding(0, 20, 0, 8) })
        }
        fun button(label: String, click: () -> Unit) {
            val b = Button(this).apply { text = label; isAllCaps = false; setOnClickListener { click() } }
            buttons.add(b); layout.addView(b)
        }
        fun run(phase: String) { Work.start(applicationContext, phase); handler.removeCallbacks(update); handler.post(update) }
        button("Доп. проверки CELL-06.4") { run("tests") }
        section("1. Обычное восстановление после закрытия процесса")
        button("Подготовить обычное восстановление") { run("prepare") }
        section("2. Прерванная запись")
        button("Тест прерванной записи") { run("interrupt") }
        section("Следующие шаги для выбранного сценария")
        button("2. Закрыть тестовый процесс") {
            if (Work.running) {
                Toast.makeText(this, "Дождитесь завершения worker", Toast.LENGTH_LONG).show()
            } else if (AndroidAdapterChecks(applicationContext).checkpointExists()) {
                AlertDialog.Builder(this).setMessage("Будет закрыт только CELL Adapter Gate. Затем откройте его снова.")
                    .setNegativeButton("Отмена", null).setPositiveButton("Закрыть gate") { _, _ ->
                        if (!Work.running) {
                            finishAndRemoveTask(); android.os.Process.killProcess(android.os.Process.myPid())
                        }
                    }.show()
            } else Toast.makeText(this, "Сначала подготовьте checkpoint", Toast.LENGTH_LONG).show()
        }
        button("3. Проверить после перезапуска") { run("verify") }
        button("Очистить тестовый checkpoint") { run("clear") }
        button("Сохранить отчёт TXT") {
            exporting = status.text.toString()
            try {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, "CELL-06.5-report.txt")
                }, 1)
            } catch (_: Exception) { Toast.makeText(this, "Сохранение недоступно", Toast.LENGTH_LONG).show() }
        }
        status = TextView(this).apply { setTextIsSelectable(true) }
        section("Отчёт")
        layout.addView(status)
        // Scroll controls as well as the report: no clipped test button on A52.
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(layout, android.widget.FrameLayout.LayoutParams(-1, -2))
        })
    }
    override fun onResume() { super.onResume(); handler.post(update) }
    override fun onPause() { handler.removeCallbacks(update); super.onPause() }
    override fun onSaveInstanceState(out: Bundle) { out.putString("export", exporting); super.onSaveInstanceState(out) }
    @Deprecated("legacy Android callback")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 1 && result == RESULT_OK && data?.data != null && exporting != null) {
            try {
                contentResolver.openOutputStream(data.data!!, "wt").use {
                    requireNotNull(it).write(requireNotNull(exporting).toByteArray())
                }
                Toast.makeText(this, "Отчёт сохранён", Toast.LENGTH_LONG).show()
            } catch (_: Exception) { Toast.makeText(this, "Ошибка экспорта", Toast.LENGTH_LONG).show() }
        }
        exporting = null
    }
}
