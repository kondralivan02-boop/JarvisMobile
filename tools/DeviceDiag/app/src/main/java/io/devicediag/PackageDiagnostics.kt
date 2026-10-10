package io.devicediag

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

@Suppress("DEPRECATION")
class PackageDiagnostics(private val context: Context) {
    private val pm = context.packageManager
    private val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.MATCH_DISABLED_COMPONENTS
    fun info(name: String, components: Boolean = false): PackageInfo = pm.getPackageInfo(name,
        flags or if (components) PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS or PackageManager.GET_RECEIVERS or PackageManager.GET_META_DATA else 0)
    fun components(p: PackageInfo): List<String> =
        (p.activities.orEmpty().map { "Activity: ${it.name}" } + p.services.orEmpty().map { "Service: ${it.name}" } +
            p.providers.orEmpty().map { "Provider: ${it.name}" } + p.receivers.orEmpty().map { "Receiver: ${it.name}" })
    fun label(p: PackageInfo): String = p.applicationInfo?.loadLabel(pm)?.toString() ?: p.packageName
    fun knownGoogleCertificate(p: PackageInfo): Boolean {
        val signatures = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners.orEmpty() else p.signatures.orEmpty()
        return signatures.any { digest(it.toByteArray(), "SHA-1") == "38918a453d07199354f8b19af05ec6562ced5788" }
    }
    fun certificates(p: PackageInfo): JSONObject {
        val current = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners.orEmpty() else p.signatures.orEmpty()
        val history = if (Build.VERSION.SDK_INT >= 28 && p.signingInfo?.hasMultipleSigners() == false) p.signingInfo?.signingCertificateHistory.orEmpty() else emptyArray()
        return JSONObject().put("Количество текущих", current.size)
            .put("SHA-256 текущих", current.map { digest(it.toByteArray(), "SHA-256") }.json())
            .put("SHA-256 истории", history.map { digest(it.toByteArray(), "SHA-256") }.json())
            .put("Пояснение", CERTIFICATE_NOTE)
    }
    fun permissions(p: PackageInfo): JSONArray = JSONArray().apply {
        p.requestedPermissions.orEmpty().forEachIndexed { index, name ->
            val granted = (p.requestedPermissionsFlags?.getOrNull(index) ?: 0) and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
            put(JSONObject().put("permission", name).put("granted", granted))
        }
    }
    fun detail(p: PackageInfo): JSONObject {
        val app = p.applicationInfo
        val d = JSONObject().put("packageName", p.packageName).put("label", label(p))
            .put("versionName", p.versionName ?: "НЕДОСТУПНО")
            .put("versionCode", if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong())
            .put("enabled", app?.enabled ?: JSONObject.NULL)
            .put("systemApp", app?.let { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 } ?: JSONObject.NULL)
            .put("firstInstallTime", p.firstInstallTime).put("lastUpdateTime", p.lastUpdateTime)
            .put("targetSdk", app?.targetSdkVersion ?: JSONObject.NULL).put("minSdk", app?.minSdkVersion ?: JSONObject.NULL)
            .put("APK path", app?.sourceDir ?: "НЕДОСТУПНО")
            .put("Разрешения", permissions(p)).put("Сертификаты PackageManager", certificates(p))
        d.put("installer", try {
            (if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(p.packageName).installingPackageName else pm.getInstallerPackageName(p.packageName)) ?: "Не указан Android"
        } catch (_: Exception) { "НЕДОСТУПНО ИЗ-ЗА ОГРАНИЧЕНИЙ ANDROID" })
        return d
    }
    fun visible(): List<PackageInfo> = pm.getInstalledPackages(flags).sortedBy { it.packageName }
    fun describe(name: String): Any = try { detail(info(name)) } catch (_: PackageManager.NameNotFoundException) {
        "НЕ НАЙДЕН В ТЕКУЩЕМ ПРОФИЛЕ / НЕДОСТУПЕН PACKAGE MANAGER"
    } catch (e: Exception) { "НЕДОСТУПНО: ${e.javaClass.simpleName}" }
    fun collect(s: Section) {
        val packages = visible()
        s.put("Количество видимых", packages.size)
        s.put("Лимит подробного списка", 250)
        s.put("Список ограничен", packages.size > 250)
        s.put("Профиль", "Только пакеты, доступные PackageManager текущего пользователя; не другие профили")
        s.put("Пакеты", JSONArray().apply {
            packages.take(250).forEach { p ->
                try { put(detail(p)) } catch (e: Exception) { put(JSONObject().put("packageName", p.packageName).put("Ошибка", "НЕДОСТУПНО: ${e.javaClass.simpleName}")); s.partial = true }
            }
        })
        listOf("com.google.android.gms", "com.android.vending", "com.google.android.gsf", "com.huawei.appmarket").forEach { s.check(it) { describe(it) } }
        s.check("GBox / контейнеры") {
            packages.filter { p -> DiagnosticRules.isGbox(p.packageName, runCatching { label(p) }.getOrDefault("")) }
                .map { "${it.packageName}: ${label(it)}" }.json()
        }
        s.put("Другие известные контейнеры", JSONArray().apply {
            listOf("com.gbox.android", "com.gbox.huawei", "com.gspace.android", "com.ludashi.dualspace", "com.excelliance.multiaccounts").forEach {
                put(JSONObject().put("package", it).put("Данные", describe(it)))
            }
        })
    }
    companion object {
        fun digest(bytes: ByteArray, algorithm: String): String = MessageDigest.getInstance(algorithm).digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
