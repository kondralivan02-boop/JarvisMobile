package io.devicediag

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var report: JSONObject? = null
    private var generation = 0
    private lateinit var status: TextView
    private lateinit var collect: Button
    private lateinit var exporter: ReportExporter
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.decorView.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        exporter = ReportExporter(applicationContext)
        status = findViewById(R.id.status)
        collect = findViewById(R.id.collect)
        val shell = when (DiagnosticRules.vendor(Build.MANUFACTURER, Build.BRAND)) {
            "huawei" -> "Huawei EMUI/HarmonyOS: версия недоступна публичному API"
            "samsung" -> "Samsung One UI: версия недоступна публичному API"
            else -> "Оболочка: версия недоступна публичному API"
        }
        findViewById<TextView>(R.id.device).text = "${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n$shell"
        collect.setOnClickListener { collectReport() }
        findViewById<Button>(R.id.view_report).setOnClickListener { preview() }
        findViewById<Button>(R.id.copy).setOnClickListener { copyReport() }
        findViewById<Button>(R.id.save_txt).setOnClickListener { saveDocument(false) }
        findViewById<Button>(R.id.save_json).setOnClickListener { saveDocument(true) }
        findViewById<Button>(R.id.share).setOnClickListener { share() }
        val captured = generation
        worker.execute {
            val old = exporter.load()
            runOnUiThread { if (!isDestroyed && captured == generation && old != null) showResult(old) }
        }
    }
    private fun collectReport() {
        generation++
        val captured = generation
        collect.isEnabled = false
        findViewById<View>(R.id.results).visibility = View.GONE
        status.text = "Собираю отчёт… Только чтение публичных API"
        worker.execute {
            try {
                val result = Diagnostics.run(applicationContext)
                exporter.persist(result)
                runOnUiThread { if (!isDestroyed && captured == generation) { collect.isEnabled = true; showResult(result) } }
            } catch (e: Exception) {
                runOnUiThread { if (!isDestroyed && captured == generation) { collect.isEnabled = true; status.text = "Ошибка: ${e.javaClass.simpleName}. Предыдущий отчёт сохранён."; if (report != null) findViewById<View>(R.id.results).visibility = View.VISIBLE } }
            }
        }
    }
    private fun showResult(result: JSONObject) {
        report = result
        status.text = "Последняя диагностика: ${result.optString("date")}\nСтатус: ${result.optString("status")}"
        findViewById<View>(R.id.results).visibility = View.VISIBLE
    }
    private fun preview() {
        val data = report ?: return
        val full = exporter.txt(data)
        val text = if (full.length > 200_000) full.take(200_000) + "\nПРЕДПРОСМОТР ОГРАНИЧЕН. Полный отчёт доступен через Сохранить TXT/JSON или Поделиться." else full
        val view = TextView(this).apply { this.text = text; textSize = 13f; setTextIsSelectable(true); setPadding(20, 12, 20, 12) }
        AlertDialog.Builder(this).setTitle("Отчёт DeviceDiag").setView(ScrollView(this).apply { addView(view) }).setPositiveButton("Закрыть", null).show()
    }
    private fun copyReport() {
        val data = report ?: return
        val text = exporter.txt(data)
        // Clipboard is a Binder transaction: do not truncate silently or exceed its limit.
        if (text.length > 300_000) { toast("Отчёт слишком большой для буфера. Используйте Сохранить TXT или Поделиться."); return }
        try { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DeviceDiag", text)); toast("Отчёт скопирован") }
        catch (_: Exception) { toast("Копирование недоступно. Сохраните TXT.") }
    }
    @Suppress("DEPRECATION")
    private fun saveDocument(json: Boolean) {
        if (report == null) return
        try {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(if (json) "application/json" else "text/plain").putExtra(Intent.EXTRA_TITLE, if (json) "DeviceDiag.json" else "DeviceDiag.txt"), if (json) 102 else 101)
        } catch (_: Exception) { toast("Системный выбор файла недоступен") }
    }
    @Deprecated("Legacy Activity API is intentionally used without extra dependencies")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || requestCode !in 101..102) return
        val uri = data?.data ?: return
        worker.execute {
            try {
                val file = File(filesDir, if (requestCode == 102) "DeviceDiag.json" else "DeviceDiag.txt")
                requireNotNull(contentResolver.openOutputStream(uri, "w")).use { output -> file.inputStream().use { it.copyTo(output) } }
                runOnUiThread { if (!isDestroyed) toast("Отчёт сохранён") }
            } catch (_: Exception) { runOnUiThread { if (!isDestroyed) toast("Не удалось сохранить отчёт в выбранный файл") } }
        }
    }
    private fun share() {
        val data = report ?: return
        worker.execute {
            try {
                File(cacheDir, "DeviceDiag.txt").writeText(exporter.txt(data), Charsets.UTF_8)
                runOnUiThread {
                    if (!isDestroyed) {
                        val uri = Uri.parse("content://io.devicediag.reports/DeviceDiag.txt")
                        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                            .apply {
                                clipData = ClipData.newRawUri("DeviceDiag", uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        try { startActivity(Intent.createChooser(intent, "Поделиться отчётом")) }
                        catch (_: Exception) { toast("Нет доступного приложения для передачи") }
                    }
                }
            } catch (_: Exception) { runOnUiThread { if (!isDestroyed) toast("Не удалось подготовить отчёт") } }
        }
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    override fun onDestroy() { generation++; worker.shutdownNow(); super.onDestroy() }
}
