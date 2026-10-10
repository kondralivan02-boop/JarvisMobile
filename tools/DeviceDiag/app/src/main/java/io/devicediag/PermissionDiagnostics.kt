package io.devicediag

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import org.json.JSONObject

@Suppress("DEPRECATION")
class PermissionDiagnostics(private val context: Context) {
    fun collect(s: Section) {
        s.check("DeviceDiag permissions") { PackageDiagnostics(context).permissions(context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)) }
        s.put("Разрешения не запрашиваются", "GET_ACCOUNTS остаётся невыданным, если пользователь его не предоставил; приложение не открывает запрос разрешений.")
        s.put("INTERNET", "НЕ ОБЪЯВЛЕНО; сетевых запросов нет")
    }
    fun readiness(s: Section) {
        s.put("Контекст разрешений", "Ниже grants самого DeviceDiag. Они не отражают разрешения Jarvis или других приложений. Наличие API не означает авторизацию действий.")
        listOf("android.permission.RECORD_AUDIO", "android.permission.CAMERA", "android.permission.BLUETOOTH_CONNECT", "android.permission.POST_NOTIFICATIONS").forEach { name ->
            s.check(name) {
                JSONObject().put("grant DeviceDiag", if (context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED) "РАЗРЕШЕНИЕ ВЫДАНО" else "РАЗРЕШЕНИЕ НЕ ВЫДАНО")
                    .put("Применимость", when {
                        name.endsWith("POST_NOTIFICATIONS") && Build.VERSION.SDK_INT < 33 -> "Не требуется до Android 13"
                        name.endsWith("BLUETOOTH_CONNECT") && Build.VERSION.SDK_INT < 31 -> "Не требуется до Android 12"
                        else -> "Не запрашивается DeviceDiag; приложение автоматизации должно запросить отдельно"
                    })
            }
        }
        s.put("AccessibilityService", "API ДОСТУПЕН; включение требует действия пользователя, не выполняется")
        s.put("NotificationListenerService", "API ДОСТУПЕН; доступ требует действия пользователя, не запрашивается")
        s.check("SpeechRecognizer") { if (SpeechRecognizer.isRecognitionAvailable(context)) "API ДОСТУПЕН" else "НЕДОСТУПНО: сервис распознавания не обнаружен" }
        s.put("Foreground services", "API ДОСТУПЕН; ограничения Android/OEM и разрешения должны проверяться приложением при запуске, сервисы не запускаются")
        s.put("MediaProjection", "API ДОСТУПЕН; ТРЕБУЕТ ДЕЙСТВИЯ ПОЛЬЗОВАТЕЛЯ для каждого сеанса")
        s.check("Overlay capability DeviceDiag") { if (Settings.canDrawOverlays(context)) "РАЗРЕШЕНИЕ ВЫДАНО" else "ТРЕБУЕТ ДЕЙСТВИЯ ПОЛЬЗОВАТЕЛЯ; не запрашивается" }
        s.check("Battery optimization exemption DeviceDiag") { if (context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) "Исключение уже активно" else "Не исключён; запрос исключения не выполняется" }
        listOf(PackageManager.FEATURE_BLUETOOTH, PackageManager.FEATURE_NFC, PackageManager.FEATURE_TELEPHONY).forEach { name -> s.check(name) { if (context.packageManager.hasSystemFeature(name)) "API ДОСТУПЕН" else "НЕДОСТУПНО" } }
    }
}
