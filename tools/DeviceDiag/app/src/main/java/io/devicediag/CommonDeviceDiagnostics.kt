package io.devicediag

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject

class CommonDeviceDiagnostics(private val context: Context) {
    fun collect(s: Section) {
        s.put("Производитель", Build.MANUFACTURER); s.put("Бренд", Build.BRAND); s.put("Модель", Build.MODEL)
        s.put("device", Build.DEVICE); s.put("product", Build.PRODUCT); s.put("hardware", Build.HARDWARE); s.put("board", Build.BOARD)
        s.put("Android", Build.VERSION.RELEASE); s.put("SDK/API", Build.VERSION.SDK_INT)
        s.put("Build ID", Build.ID); s.put("Fingerprint", Build.FINGERPRINT); s.put("Номер сборки", Build.DISPLAY)
        s.put("Патч безопасности", Build.VERSION.SECURITY_PATCH)
        s.put("ABI", Build.SUPPORTED_ABIS.firstOrNull()); s.put("Поддерживаемые ABI", Build.SUPPORTED_ABIS.toList().json())
        s.put("Архитектура процесса", System.getProperty("os.arch")); s.put("uptimeMs", SystemClock.elapsedRealtime())
        s.check("boot count") { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }
        s.unavailable("verified boot state"); s.unavailable("Состояние загрузчика")
        s.check("Аккумулятор") {
            val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: error("No battery data")
            val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            JSONObject().put("Заряд %", if (level >= 0 && scale > 0) level * 100 / scale else "НЕДОСТУПНО")
                .put("Температура °C", if (b.hasExtra(BatteryManager.EXTRA_TEMPERATURE)) b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0 else "НЕДОСТУПНО")
                .put("Технология", b.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "НЕДОСТУПНО")
                .put("Статус", when (b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) { 2 -> "заряжается"; 3 -> "разряжается"; 4 -> "не заряжается"; 5 -> "полный"; else -> "неизвестно" })
                .put("Состояние", when (b.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) { 2 -> "нормальное"; 3 -> "перегрев"; 4 -> "неисправность"; 5 -> "перенапряжение"; 6 -> "сбой"; 7 -> "холод"; else -> "неизвестно" })
                .put("Подключённое питание, код", b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))
        }
    }
}
