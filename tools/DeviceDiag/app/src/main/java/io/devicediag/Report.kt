package io.devicediag

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val UNAVAILABLE = "НЕДОСТУПНО БЕЗ SHELL/ROOT"
const val CERTIFICATE_NOTE = "Это сертификат, который PackageManager возвращает приложению. Сам по себе он не доказывает полную работоспособность системной подмены подписи."

class Section(val title: String) {
    val data = JSONObject()
    var partial = false
    fun put(key: String, value: Any?) { data.put(key, value ?: "НЕДОСТУПНО") }
    fun unavailable(key: String, reason: String = UNAVAILABLE) { partial = true; put(key, reason) }
    fun check(key: String, block: () -> Any?) {
        try { put(key, block()) } catch (e: Exception) {
            unavailable(key, if (e is SecurityException) "НЕДОСТУПНО ИЗ-ЗА ОГРАНИЧЕНИЙ ANDROID" else "НЕДОСТУПНО: ${e.javaClass.simpleName}")
        }
    }
}

object Diagnostics {
    fun run(context: Context): JSONObject {
        val sections = mutableListOf<Section>()
        fun module(title: String, work: (Section) -> Unit) {
            val section = Section(title)
            try { work(section) } catch (e: Exception) { section.unavailable("Ошибка модуля", "НЕДОСТУПНО: ${e.javaClass.simpleName}") }
            sections += section
        }
        val packages = PackageDiagnostics(context)
        module("УСТРОЙСТВО", CommonDeviceDiagnostics(context)::collect)
        module("ПАМЯТЬ И ОБОРУДОВАНИЕ", HardwareDiagnostics(context)::collect)
        module("ПАКЕТЫ", packages::collect)
        module("GOOGLE / MICROG", GoogleMicroGDiagnostics(context, packages)::collect)
        val googleData = sections.last().data
        module("ПОДПИСЬ") { s ->
            s.put("Пояснение", CERTIFICATE_NOTE)
            for (key in listOf("SIGNATURE SPOOFING API", "MICROG FAKE SIGNATURE PERMISSION", "HUAWEI SIGNATURE MECHANISM", "PACKAGE MANAGER CERTIFICATE", "Доказательство системной подмены")) {
                s.put(key, googleData.opt(key) ?: "НЕДОСТУПНО ДЛЯ ПРОВЕРКИ")
            }
        }
        module("HUAWEI SIGNATURE SERVICE") { s ->
            s.put("Статус", googleData.opt("HUAWEI SIGNATURE SERVICE") ?: "НЕДОСТУПНО ДЛЯ ПРОВЕРКИ")
            s.put("Совпадения", googleData.opt("Компоненты signature / Huawei / microG") ?: "НЕДОСТУПНО ДЛЯ ПРОВЕРКИ")
            s.put("Работоспособность", "Не тестировалась: компоненты не запускаются")
        }
        when (DiagnosticRules.vendor(Build.MANUFACTURER, Build.BRAND)) {
            "huawei" -> module("HUAWEI / ПРОШИВКА", HuaweiDiagnostics(context, packages)::collect)
            "samsung" -> module("SAMSUNG / ПРОШИВКА", SamsungDiagnostics(context, packages)::collect)
            else -> module("ПРОШИВКА") { it.put("Сборка", Build.DISPLAY); it.unavailable("Версия оболочки", "Нет стандартного публичного API") }
        }
        module("ANDROID SERVICES", AndroidServicesDiagnostics(context)::collect)
        module("JARVIS / AUTOMATION READINESS", PermissionDiagnostics(context)::readiness)
        module("РАЗРЕШЕНИЯ", PermissionDiagnostics(context)::collect)
        module("ОГРАНИЧЕНИЯ ДИАГНОСТИКИ") { s ->
            listOf("Полная работа signature spoofing", "Содержимое dumpsys", "Скрытые binder services", "AppOps других приложений", "Полнота privileged permissions", "Скрытые системные свойства", "Процессы других приложений", "Внутреннее состояние Google Play Services", "Закрытые системные логи").forEach { s.unavailable(it) }
            s.put("Пределы профиля", "Пакеты и аккаунты относятся только к текущему Android-профилю; рабочий профиль и другие пользователи могут быть недоступны.")
            s.put("Безопасность", "Нет сети, shell, root, изменения настроек/разрешений/пакетов. Отчёт хранится локально. Передача только по кнопке пользователя.")
        }
        module("ИТОГ") { s ->
            s.put("ПОДТВЕРЖДЕНО", "Сведения ниже возвращены публичными Android API в текущем профиле. Наличие API не означает право выполнить действие.")
            s.put("НЕ ПОДТВЕРЖДЕНО", "Работоспособность Google/microG, вход в аккаунт, доставка push, signature spoofing, выполнение автоматизации; сеть и действия не тестировались.")
            s.put("НЕДОСТУПНО ДЛЯ ПРОВЕРКИ", "Закрытые данные перечислены в разделе ограничений. Нулевое число доступных аккаунтов не доказывает отсутствие аккаунтов.")
        }
        val formatted = JSONObject()
        sections.forEach { formatted.put(it.title, it.data) }
        return JSONObject().put("schemaVersion", 1).put("app", "DeviceDiag").put("version", BuildConfig.VERSION_NAME)
            .put("date", SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date()))
            .put("status", if (sections.any { it.partial }) "частично" else "завершено").put("sections", formatted)
    }
}

fun List<String>.json(): JSONArray = JSONArray(this)
