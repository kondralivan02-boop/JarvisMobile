package io.jarvis.cell07.storagegate

import android.app.Activity
import android.os.Bundle
import android.widget.*
import android.content.Intent
import java.util.concurrent.Executors

class StorageActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var report = "NOT RUN"
    private lateinit var text: TextView
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        report = state?.getString("report") ?: "NOT RUN"
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text = TextView(this).apply { this.text = report }
        val run = Button(this).apply { this.text = "Запустить тест" }
        run.setOnClickListener {
            run.isEnabled = false
            val app = applicationContext
            worker.execute {
                val result = try { StorageChecks(app).run() } catch (e: Exception) { "FAIL: ${e.javaClass.simpleName}" }
                runOnUiThread { if (!isDestroyed) { report = result; text.text = result; run.isEnabled = true } }
            }
        }
        val save = Button(this).apply { this.text = "Сохранить отчёт" }
        save.setOnClickListener { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            type = "text/plain"; addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_TITLE, "CELL-07.1.txt")
        }, 1) }
        layout.addView(run); layout.addView(save); layout.addView(text)
        setContentView(ScrollView(this).apply { addView(layout) })
    }
    override fun onSaveInstanceState(out: Bundle) { out.putString("report", report); super.onSaveInstanceState(out) }
    @Deprecated("Legacy SAF callback") override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 1 && result == RESULT_OK) try {
            data?.data?.let { uri -> contentResolver.openOutputStream(uri)?.use { it.write(report.toByteArray()) } }
        } catch (_: Exception) { Toast.makeText(this, "Ошибка сохранения", Toast.LENGTH_SHORT).show() }
    }
    override fun onDestroy() { worker.shutdown(); super.onDestroy() }
}
