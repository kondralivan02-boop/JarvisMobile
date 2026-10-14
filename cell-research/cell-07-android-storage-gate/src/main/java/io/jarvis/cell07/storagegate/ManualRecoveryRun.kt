package io.jarvis.cell07.storagegate

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.time.Instant
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Process-owned worker, no Activity references; bounded redacted report per enum scenario. */
object ManualRecoveryRun {
    data class View(val mode: RecoveryMode, val status: String, val report: String)
    @Volatile var busy = false; private set
    @Volatile var view = View(RecoveryMode.READ, "NOT RUN", "Тест ещё не запускался."); private set
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(1)).apply {
        allowCoreThreadTimeOut(true)
    }
    private val exportWorker = ThreadPoolExecutor(0, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(1))
    fun export(resolver: android.content.ContentResolver, uri: android.net.Uri, text: String, done: (Boolean) -> Unit) {
        try { exportWorker.execute {
            val success = try {
                resolver.openOutputStream(uri, "wt").use { requireNotNull(it).write(text.toByteArray(Charsets.UTF_8)) }; true
            } catch (_: Exception) { false }
            done(success)
        } } catch (_: RuntimeException) { done(false) }
    }
    private fun file(context: Context, mode: RecoveryMode) =
        AtomicFile(File(context.filesDir, "cell072-reports/${mode.name}.txt"))
    private fun header(mode: RecoveryMode) =
        "CELL-07.2 — ручное восстановление\nСценарий: ${mode.name}\n" +
        "Пакет: io.jarvis.cell07.storagegate\nВерсия: 0.3-cell-07.2-manual\n" +
        "BUILD_REF: ${BuildConfig.GATE_BUILD_REF}\nAndroid API: ${Build.VERSION.SDK_INT}\n" +
        "Только синтетические записи. OFF по умолчанию.\n" +
        "Проверки сценария: " + when (mode) {
            RecoveryMode.READ -> "запись v2, кандидат v7, точная версия, запрет повторного подтверждения"
            RecoveryMode.OFF -> "OFF при запуске без доступа к ключу, чтение только после явного ON внутри теста"
            RecoveryMode.DELETE -> "удалённая запись отсутствует, другая запись сохранена, восстановление удалённой запрещено"
            RecoveryMode.WIPE -> "основной и временный файлы отсутствуют, история пуста, новый ключ не создаётся"
            RecoveryMode.INTERRUPTED -> "пауза после encrypted tmp flush до rename, исходная запись сохранена, незавершённая не восстановлена"
            RecoveryMode.TAMPERED -> "отказ чтения и записи повреждённого ciphertext, сохранение исходных байтов"
            RecoveryMode.MISSING_KEY -> "отказ без ключа, запрет его регенерации поверх истории, ciphertext сохранён"
        } + "\n"
    private fun load(context: Context, mode: RecoveryMode): String {
        val target = file(context, mode)
        return if (!target.baseFile.exists() && !File(target.baseFile.path + ".bak").exists()) header(mode) else {
            check(target.baseFile.length() <= 32_768 && File(target.baseFile.path + ".bak").length() <= 32_768)
            target.openRead().use { it.readBytes().toString(Charsets.UTF_8) }
        }
    }
    private fun save(context: Context, mode: RecoveryMode, report: String) {
        val target = file(context, mode)
        target.baseFile.parentFile!!.mkdirs()
        val output = target.startWrite()
        try { output.write(report.toByteArray(Charsets.UTF_8)); target.finishWrite(output) }
        catch (e: Exception) { target.failWrite(output); throw e }
    }
    @Synchronized fun start(context: Context, mode: RecoveryMode, action: String): Boolean {
        if (busy) return false
        busy = true
        val app = context.applicationContext
        try { worker.execute {
            var report = header(mode)
            var status = "NOT RUN"
            try {
                report = load(app, mode)
                val gate = AndroidRecoveryGate(app)
                val state = CheckpointState.valueOf(gate.phase("inspect", mode))
                var message = ""
                if (action == "refresh") {
                    // Persisted PASS applies to its recorded run, never to a new scenario.
                    status = report.lineSequence().lastOrNull { it.startsWith("Итог: ") }?.removePrefix("Итог: ") ?: "NOT RUN"
                    if (state == CheckpointState.EXPIRED) {
                        status = "NOT RUN"; message = "Ожидание INTERRUPTED истекло. Поток освобождён; очистите тест и повторите."
                    } else if (state == CheckpointState.SAME_PROCESS && status != "FAIL") {
                        status = "NOT RUN"
                    }
                    if (message.isNotBlank()) report += "\n${Instant.now()}: $message\nИтог: $status\n"
                } else {
                    report += "\n${Instant.now()}: этап $action начат; результат ещё NOT RUN\n"
                    save(app, mode, bounded(mode, report)) // Survives death between checkpoint and UI callback.
                    when (action) {
                        "prepare" -> {
                            if (state != CheckpointState.EMPTY) {
                                status = "NOT RUN"; message = "Контрольная точка уже существует. Сначала экспортируйте отчёт и очистите тест."
                            } else {
                                gate.phase("prepare", mode)
                                message = "Контрольная точка сохранена. Настройки Android → Приложения → CELL-07.2 Storage Gate → Принудительная остановка. Затем откройте приложение и проверьте восстановление."
                                if (mode == RecoveryMode.INTERRUPTED) message += " Выполните остановку в течение 3 минут."
                            }
                        }
                        "verify" -> when (state) {
                            CheckpointState.EMPTY, CheckpointState.PARTIAL -> {
                                message = "Нет завершённой контрольной точки. Подготовьте тест; при остатках используйте очистку."
                            }
                            CheckpointState.SAME_PROCESS -> {
                                message = "Процесс не сменился. Сворачивание и пересоздание экрана не являются смертью процесса. Выполните принудительную остановку через настройки Android."
                            }
                            CheckpointState.EXPIRED -> {
                                message = "Истекли 3 минуты ожидания прерванной записи. Сценарий не проверен; очистите тест и повторите."
                            }
                            CheckpointState.NEW_PROCESS -> {
                                gate.phase("verify", mode); status = "PASS"
                                message = "Смена processToken подтверждена. Проверки сценария выполнены; после проверки память OFF."
                            }
                        }
                        "cleanup" -> {
                            gate.phase("cleanup", mode)
                            message = "Тестовые файлы и ключ выбранного сценария удалены. Отчёт сохранён. Новый тест ещё NOT RUN."
                        }
                        else -> error("Unknown UI action")
                    }
                    report += "${Instant.now()}: $message\nИтог: $status\n"
                }
                report = bounded(mode, report)
                save(app, mode, report)
            } catch (e: Exception) {
                status = "FAIL"
                report += "\n${Instant.now()}: Ошибка этапа $action [${e.javaClass.simpleName}].\n" +
                    "Контрольную точку не перезаписывать; экспортируйте отчёт перед очисткой.\nИтог: FAIL\n"
                try { save(app, mode, bounded(mode, report)) }
                catch (_: Exception) { report += "FAIL: не удалось сохранить отчёт; текущий текст можно экспортировать.\n" }
            } finally {
                view = View(mode, status, bounded(mode, report)); busy = false
            }
        } } catch (_: RuntimeException) { busy = false; return false }
        return true
    }
    private fun bounded(mode: RecoveryMode, text: String): String {
        if (text.length <= 12_000) return text
        return header(mode) + "Старые этапы сокращены по лимиту отчёта.\n" + text.takeLast(10_000)
    }
}
