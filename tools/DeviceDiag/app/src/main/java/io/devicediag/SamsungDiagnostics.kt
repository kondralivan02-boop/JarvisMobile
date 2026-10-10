package io.devicediag

import android.content.Context
import android.os.Build

class SamsungDiagnostics(private val context: Context, private val packages: PackageDiagnostics) {
    fun collect(s: Section) {
        s.put("Оболочка", "Samsung; точная версия One UI не предоставляется стандартным Android API")
        s.put("Samsung build", Build.DISPLAY)
        s.unavailable("One UI version"); s.unavailable("CSC"); s.unavailable("Knox warranty / bootloader state")
        listOf("com.osp.app.signin", "com.sec.spp.push", "com.samsung.android.lool", "com.samsung.android.sm", "com.samsung.accessibility", "com.samsung.android.knox.containercore", "com.android.systemui", "com.android.bluetooth", "com.android.nfc").forEach { s.check(it) { packages.describe(it) } }
        s.check("Knox / Samsung public features") {
            context.packageManager.systemAvailableFeatures.filter { it.name?.let { n -> n.contains("knox", true) || n.contains("samsung", true) } == true }
                .take(60).map { "${it.name}; featureVersion=${it.version}" }.json()
        }
        s.put("Пояснение Knox", "Наличие пакетов/feature names — публичные признаки, не проверка Knox attestation или warranty bit.")
        s.check("Samsung accessibility / device care packages") { packages.visible().filter { it.packageName.contains("samsung") && listOf("accessibility", "battery", "devicecare", "notification", "bluetooth", "nfc").any { term -> it.packageName.contains(term, true) } }.take(60).map { it.packageName }.json() }
    }
}
