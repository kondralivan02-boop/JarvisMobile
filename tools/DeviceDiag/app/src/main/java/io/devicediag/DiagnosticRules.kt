package io.devicediag

import java.util.Locale

object DiagnosticRules {
    const val UNKNOWN = "Не удалось определить достоверно"
    const val GOOGLE = "Вероятно оригинальные Google Play Services"
    const val MICROG = "Вероятно microG"
    fun vendor(manufacturer: String, brand: String): String {
        val text = "$manufacturer $brand".lowercase(Locale.ROOT)
        return when { "huawei" in text -> "huawei"; "samsung" in text -> "samsung"; else -> "other" }
    }
    fun interestingComponent(name: String): Boolean =
        listOf("huawei", "signature", "diff", "fake", "spoof", "microg").any { it in name.lowercase(Locale.ROOT) }
    fun isGbox(pkg: String, label: String): Boolean =
        "gbox" in "$pkg $label".lowercase(Locale.ROOT) || pkg in setOf("com.gbox.android", "com.gbox.huawei", "com.gspace.android")
    fun implementation(label: String, components: List<String>, knownGoogleCertificate: Boolean): String {
        val microg = components.any { it.startsWith("org.microg.") }
        val google = components.any { it.startsWith("com.google.android.gms.") }
        return when {
            "microg" in label.lowercase(Locale.ROOT) && microg -> MICROG
            knownGoogleCertificate && google && "google" in label.lowercase(Locale.ROOT) && !microg -> GOOGLE
            else -> UNKNOWN
        }
    }
}
