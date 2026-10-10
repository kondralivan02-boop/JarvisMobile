package io.devicediag

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.camera2.CameraManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo

@Suppress("DEPRECATION")
class AndroidServicesDiagnostics(private val context: Context) {
    fun collect(s: Section) {
        val pm = context.packageManager
        fun feature(key: String, name: String) { s.check(key) { if (pm.hasSystemFeature(name)) "АППАРАТНАЯ ВОЗМОЖНОСТЬ ОБНАРУЖЕНА" else "НЕДОСТУПНО / НЕ ОБЪЯВЛЕНО УСТРОЙСТВОМ" } }
        feature("Bluetooth", PackageManager.FEATURE_BLUETOOTH); feature("Wi-Fi", PackageManager.FEATURE_WIFI)
        feature("NFC", PackageManager.FEATURE_NFC); feature("Телефония", PackageManager.FEATURE_TELEPHONY)
        feature("Камера", PackageManager.FEATURE_CAMERA_ANY); feature("Микрофон", PackageManager.FEATURE_MICROPHONE)
        listOf(Context.BLUETOOTH_SERVICE, Context.WIFI_SERVICE, Context.NFC_SERVICE, Context.TELEPHONY_SERVICE, Context.CAMERA_SERVICE, Context.ACCESSIBILITY_SERVICE, Context.MEDIA_PROJECTION_SERVICE, Context.NOTIFICATION_SERVICE).forEach { name ->
            s.check("Android service: $name") { if (context.getSystemService(name) != null) "API ДОСТУПЕН" else "НЕДОСТУПНО" }
        }
        s.check("SMS capability") { context.getSystemService(TelephonyManager::class.java)?.isSmsCapable ?: false }
        s.check("Camera IDs (камеры не открываются)") { context.getSystemService(CameraManager::class.java).cameraIdList.toList().json() }
        s.put("Notification Listener API", "API ДОСТУПЕН; чтение уведомлений не выполняется")
        s.check("Настроенные notification listeners") { Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: "Ничего не возвращено Android" }
        s.check("Установленные Accessibility services") { context.getSystemService(AccessibilityManager::class.java).installedAccessibilityServiceList.map { it.id }.json() }
        s.check("Включённые Accessibility services") { context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map { it.id }.json() }
        s.put("MediaProjection API", "API ДОСТУПЕН; требует пользовательского согласия, не запрашивалось")
        s.check("SpeechRecognizer") { if (SpeechRecognizer.isRecognitionAvailable(context)) "API ДОСТУПЕН; распознавание не запускалось" else "Обработчик не обнаружен" }
        s.check("TextToSpeech services") { pm.queryIntentServices(Intent("android.intent.action.TTS_SERVICE"), 0).map { "${it.serviceInfo.packageName}/${it.serviceInfo.name}" }.json() }
        s.check("Biometric capability") {
            if (Build.VERSION.SDK_INT >= 29) {
                val manager = context.getSystemService(BiometricManager::class.java)
                val code = if (Build.VERSION.SDK_INT >= 30) manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) else manager.canAuthenticate()
                when (code) { 0 -> "API ДОСТУПЕН; биометрия настроена"; 11 -> "Есть оборудование, биометрия не зарегистрирована"; 12 -> "Нет оборудования"; 1 -> "Оборудование временно недоступно"; else -> "Android result=$code; сканирование не запускалось" }
            } else "Публичные features: fingerprint=${pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)}"
        }
        s.check("Блокировка устройства настроена") { context.getSystemService(KeyguardManager::class.java).isDeviceSecure }
        s.put("VPN capability", "VpnService API ДОСТУПЕН; пользовательское согласие не запрашивалось, VPN не запускался")
        s.check("PackageInstaller API") { pm.packageInstaller.javaClass.simpleName + ": API ДОСТУПЕН; установочных сессий не создаётся" }
        s.check("Storage Access Framework") { if (Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").addCategory(Intent.CATEGORY_OPENABLE).resolveActivity(pm) != null) "API ДОСТУПЕН" else "Обработчик не обнаружен" }
    }
}
