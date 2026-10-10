package io.devicediag

fun main() {
    var count = 0
    fun verify(condition: Boolean) { check(condition); count++ }
    verify(DiagnosticRules.vendor("HUAWEI", "huawei") == "huawei")
    verify(DiagnosticRules.vendor("samsung", "Samsung") == "samsung")
    verify(DiagnosticRules.vendor("Google", "google") == "other")
    verify(DiagnosticRules.implementation("Google Play services", listOf("com.google.android.gms.SomeService"), false) == DiagnosticRules.UNKNOWN)
    verify(DiagnosticRules.implementation("Google Play services", listOf("com.google.android.gms.SomeService"), true) == DiagnosticRules.GOOGLE)
    verify(DiagnosticRules.implementation("microG Services", listOf("org.microg.gms.SomeService"), false) == DiagnosticRules.MICROG)
    verify(DiagnosticRules.implementation("microG Services", listOf("org.microg.gms.SomeService"), true) == DiagnosticRules.MICROG)
    verify(DiagnosticRules.implementation("microG Services", emptyList(), false) == DiagnosticRules.UNKNOWN)
    verify(DiagnosticRules.interestingComponent("com.huawei.signature.diff.SignatureService"))
    verify(!DiagnosticRules.interestingComponent("com.google.NormalService"))
    verify(DiagnosticRules.isGbox("com.virtual.app", "GBox"))
    verify(!DiagnosticRules.isGbox("com.normal.app", "Calendar"))
    println("DeviceDiag rules: $count/$count PASS")
}
