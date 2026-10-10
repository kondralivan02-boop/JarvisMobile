package io.devicediag

import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

@Suppress("DEPRECATION")
class GoogleMicroGDiagnostics(private val context: Context, private val packages: PackageDiagnostics) {
    fun collect(s: Section) {
        val pm = context.packageManager
        val gms = try { packages.info("com.google.android.gms", true) } catch (e: Exception) {
            s.unavailable("Google Play Services", if (e is PackageManager.NameNotFoundException) "Пакет не найден в текущем профиле" else "НЕДОСТУПНО: ${e.javaClass.simpleName}"); null
        }
        listOf("com.google.android.gms", "com.android.vending", "com.google.android.gsf").forEach { s.check(it) { packages.describe(it) } }
        if (gms != null) {
            val components = packages.components(gms)
            val names = components.map { it.substringAfter(": ") }
            s.check("Реализация") { DiagnosticRules.implementation(packages.label(gms), names, packages.knownGoogleCertificate(gms)) }
            s.put("Признаки", JSONObject().put("label", packages.label(gms)).put("Компоненты org.microg", names.filter { it.startsWith("org.microg.") }.json())
                .put("Известный Google certificate, возвращённый PM", packages.knownGoogleCertificate(gms))
                .put("metadata keys", gms.applicationInfo?.metaData?.keySet()?.sorted().orEmpty().json()))
            s.put("Manifest components", components.json())
            val interesting = components.filter(DiagnosticRules::interestingComponent)
            s.put("Компоненты signature / Huawei / microG", interesting.json())
            val found = names.any { it == "com.huawei.signature.diff.SignatureService" || it.contains("huawei.signature", true) || it.contains("signature.diff", true) || it.contains("SignatureService", true) }
            s.put("HUAWEI SIGNATURE SERVICE", if (found) "НАЙДЕНА" else "НЕ НАЙДЕНА среди возвращённых manifest components")
            s.put("HUAWEI SIGNATURE MECHANISM", if (found) "Компонент обнаружен; работа не проверялась" else "Компонент не обнаружен; системная поддержка не доказана")
            val fake = "android.permission.FAKE_PACKAGE_SIGNATURE"
            val index = gms.requestedPermissions.orEmpty().indexOf(fake)
            val granted = index >= 0 && (gms.requestedPermissionsFlags?.getOrNull(index) ?: 0) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
            s.put("MICROG FAKE SIGNATURE PERMISSION", JSONObject().put("requested", index >= 0).put("grantedReportedByPM", granted))
            s.put("PACKAGE MANAGER CERTIFICATE", packages.certificates(gms))
            s.put("Huawei signature permissions requested by GMS", JSONArray().apply {
                gms.requestedPermissions.orEmpty().forEachIndexed { index, name ->
                    if (name.contains("huawei", true) && (name.contains("signature", true) || name.contains("fake", true))) {
                        val permission = JSONObject().put("permission", name).put("requested", true)
                            .put("grantedReportedByPM", (gms.requestedPermissionsFlags?.getOrNull(index) ?: 0) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED != 0)
                        try { permission.put("declaredBy", pm.getPermissionInfo(name, 0).packageName) }
                        catch (_: Exception) { permission.put("declaredBy", "НЕДОСТУПНО") }
                        put(permission)
                    }
                }
            })
        } else {
            s.unavailable("HUAWEI SIGNATURE SERVICE", "НЕДОСТУПНО ДЛЯ ПРОВЕРКИ: GMS package info недоступна")
            s.unavailable("MICROG FAKE SIGNATURE PERMISSION", "GMS package info недоступна")
            s.unavailable("HUAWEI SIGNATURE MECHANISM", "GMS package info недоступна")
            s.unavailable("PACKAGE MANAGER CERTIFICATE", "GMS package info недоступна")
        }
        s.check("SIGNATURE SPOOFING API") {
            try {
                val p = pm.getPermissionInfo("android.permission.FAKE_PACKAGE_SIGNATURE", 0)
                JSONObject().put("Разрешение существует", true).put("Объявлено пакетом", p.packageName).put("protectionLevel", p.protectionLevel)
            } catch (_: PackageManager.NameNotFoundException) { "Разрешение не найдено; не доказательство отсутствия других механизмов" }
        }
        s.check("Объявленные Huawei signature permissions") {
            val huawei = packages.visible().filter { it.packageName.startsWith("com.huawei.") }
            val names = huawei.flatMap { p ->
                try { pm.getPackageInfo(p.packageName, PackageManager.GET_PERMISSIONS).permissions.orEmpty().map { it.name } } catch (_: Exception) { emptyList() }
            }.filter { it.contains("signature", true) || it.contains("fake", true) }.distinct()
            names.json()
        }
        s.put("Доказательство системной подмены", "НЕВОЗМОЖНО ДОКАЗАТЬ БЕЗ SHELL/СИСТЕМНЫХ ПРАВ")
        s.put("Важное ограничение", "Наличие permission, компонента или известного сертификата не доказывает работающую подмену, Google login или push.")
        s.check("Intent Play Store") { resolves(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=io.devicediag"))) }
        s.check("Intent браузера") { resolves(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))) }
        s.check("Intent Google account settings") { resolves(Intent(Settings.ACTION_SYNC_SETTINGS).putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))) }
        s.check("Account authenticator types") { AccountManager.get(context).authenticatorTypes.map { it.type }.distinct().json() }
        s.check("Доступные аккаунты: только тип и количество") {
            if (context.checkSelfPermission(android.Manifest.permission.GET_ACCOUNTS) != PackageManager.PERMISSION_GRANTED) {
                s.partial = true
                "НЕДОСТУПНО ИЗ-ЗА ОГРАНИЧЕНИЙ ANDROID: GET_ACCOUNTS не выдано; разрешение автоматически не запрашивается"
            } else {
                val counts = AccountManager.get(context).accounts.groupingBy { it.type }.eachCount()
                JSONObject().apply { counts.forEach { (type, count) -> put(type, count) } }
            }
        }
        s.put("Примечание к аккаунтам", "Android фильтрует доступ. Ноль доступных аккаунтов не означает их отсутствие. Имена и email не читаются в отчёт.")
    }
    private fun resolves(intent: Intent): Any = intent.resolveActivity(context.packageManager)?.let { "Доступен: ${it.packageName}" } ?: "Обработчик не обнаружен"
}
