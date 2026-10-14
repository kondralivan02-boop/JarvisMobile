package io.jarvis.cell07.storagegate

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.*

/** Manual force-stop gate; all storage/Keystore/wait operations run outside UI. */
class StorageActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var selector: Spinner
    private lateinit var text: TextView
    private val buttons = mutableListOf<Button>()
    private var exportText: String? = null
    private val selected get() = RecoveryMode.entries[selector.selectedItemPosition.coerceAtLeast(0)]
    private val refresh = object : Runnable {
        override fun run() {
            render()
            if (ManualRecoveryRun.busy) handler.postDelayed(this, 250)
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        exportText = state?.getString("export_text")
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24)
        }
        layout.addView(TextView(this).apply { text = "CELL-07.2 — восстановление памяти"; textSize = 21f })
        layout.addView(TextView(this).apply {
            text = "Только синтетические записи. Jarvis не изменяется.\n" +
                "После подготовки: Настройки → Приложения → CELL-07.2 Storage Gate → Принудительная остановка.\n" +
                "Откройте приложение заново и проверьте тот же сценарий. Закрытие экрана не считается смертью процесса."
        })
        selector = Spinner(this).apply {
            adapter = ArrayAdapter(this@StorageActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("READ — чтение записи", "OFF — выключенная память", "DELETE — удаление записи",
                    "WIPE — удаление всей истории", "INTERRUPTED — прерванная запись",
                    "TAMPERED — повреждение ciphertext", "MISSING_KEY — отсутствие ключа"))
            setSelection(getPreferences(MODE_PRIVATE).getInt("mode", 0).coerceIn(0, 6))
        }
        layout.addView(selector)
        fun button(label: String, action: () -> Unit) {
            val button = Button(this).apply { text = label; setOnClickListener { action() } }
            buttons.add(button); layout.addView(button)
        }
        button("Подготовить тест") { submit("prepare") }
        button("Проверить восстановление") { submit("verify") }
        button("Очистить тест") {
            AlertDialog.Builder(this).setTitle("Очистить ${selected.name}?")
                .setMessage("Будут удалены только тестовые файлы и ключ выбранного сценария. Отчёт сохранится. Сначала экспортируйте его, если тест завершился ошибкой.")
                .setNegativeButton("Отмена", null).setPositiveButton("Очистить") { _, _ -> submit("cleanup") }.show()
        }
        button("Экспорт отчёта") {
            exportText = ManualRecoveryRun.view.report
            try {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    type = "text/plain"; addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_TITLE, "CELL-07.2-${selected.name}.txt")
                }, 1)
            } catch (_: Exception) { toast("Системный экспорт недоступен; отчёт сохранён в приложении.") }
        }
        text = TextView(this).apply { setTextIsSelectable(true) }
        layout.addView(text)
        setContentView(ScrollView(this).apply { addView(layout) })
        selector.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                getPreferences(MODE_PRIVATE).edit().putInt("mode", position).apply()
                submit("refresh")
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) { }
        }
    }
    private fun submit(action: String) {
        if (!ManualRecoveryRun.start(applicationContext, selected, action) && !ManualRecoveryRun.busy)
            toast("Не удалось запустить рабочий поток.")
        handler.removeCallbacks(refresh); handler.post(refresh)
    }
    private fun render() {
        val result = ManualRecoveryRun.view
        val ready = !ManualRecoveryRun.busy && result.mode == selected
        selector.isEnabled = !ManualRecoveryRun.busy
        buttons.forEach { it.isEnabled = ready }
        if (!ManualRecoveryRun.busy && result.mode != selected) {
            ManualRecoveryRun.start(applicationContext, selected, "refresh")
        }
        text.text = if (ManualRecoveryRun.busy || result.mode != selected) "Выполняется вне UI…" else
            "Статус: ${result.status}\nРезультат относится к этапам и времени в отчёте.\n\n${result.report}"
    }
    override fun onResume() { super.onResume(); submit("refresh") }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onSaveInstanceState(out: Bundle) { out.putString("export_text", exportText); super.onSaveInstanceState(out) }
    @Deprecated("Legacy SAF callback") override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val snapshot = exportText
        if (request == 1 && result == RESULT_OK && snapshot != null) {
            val uri = data?.data ?: return
            val resolver = applicationContext.contentResolver
            // Export a frozen redacted report; never capture Activity in the worker.
            val activity = java.lang.ref.WeakReference(this)
            val exportHandler = handler
            ManualRecoveryRun.export(resolver, uri, snapshot) { success ->
                exportHandler.post {
                    activity.get()?.takeIf { !it.isDestroyed }?.toast(
                        if (success) "Отчёт сохранён." else "Ошибка экспорта. Отчёт сохранён в приложении; повторите попытку."
                    )
                }
            }
        }
        exportText = null
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
