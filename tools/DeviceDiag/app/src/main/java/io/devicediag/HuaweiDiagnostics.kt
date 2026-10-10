package io.devicediag

import android.content.Context
import android.os.Build

class HuaweiDiagnostics(private val context: Context, private val packages: PackageDiagnostics) {
    fun collect(s: Section) {
        s.put("Оболочка", "Huawei; EMUI/HarmonyOS version нельзя надёжно определить публичным API")
        s.put("Huawei build", Build.DISPLAY)
        listOf("EMUI", "HarmonyOS-related properties", "Регион прошивки", "Скрытые Huawei system properties").forEach { s.unavailable(it) }
        listOf("com.huawei.systemmanager", "com.huawei.hidisk", "com.huawei.hicloud", "com.huawei.appmarket", "com.huawei.hiaction", "com.huawei.contentsensor", "com.huawei.hwouc", "com.huawei.aod", "com.huawei.ohos.inputmethod", "com.huawei.hwid").forEach { name -> s.check(name) { packages.describe(name) } }
        s.check("Связанные Huawei пакеты, максимум 60") {
            packages.visible().filter { it.packageName.startsWith("com.huawei.") && listOf("security", "cloud", "account", "push", "power", "battery", "notification", "multiwindow", "nfc", "bluetooth").any { term -> it.packageName.contains(term, true) } }.take(60).map { it.packageName }.json()
        }
        s.check("Huawei feature names") { context.packageManager.systemAvailableFeatures.mapNotNull { it.name }.filter { it.contains("huawei", true) || it.contains("ohos", true) }.take(60).json() }
    }
}
