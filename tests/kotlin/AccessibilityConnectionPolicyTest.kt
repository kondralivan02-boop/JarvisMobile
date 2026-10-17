package io.jarvis.mobile.accessibility

fun main() {
    var count = 0
    fun test(value: Boolean, message: String) { check(value) { message }; count++ }
    val state = AccessibilityConnectionPolicy.State
    test(AccessibilityConnectionPolicy.resolve(true, true) == state.CONNECTED, "Connected service")
    test(AccessibilityConnectionPolicy.resolve(true, false) == state.CONNECTED, "Process connection takes priority")
    test(AccessibilityConnectionPolicy.resolve(true, null) == state.CONNECTED, "Connected when manager fails")
    test(AccessibilityConnectionPolicy.resolve(false, true) == state.ENABLED_NOT_CONNECTED, "Enabled but disconnected")
    test(AccessibilityConnectionPolicy.resolve(false, false) == state.DISABLED, "Not enabled")
    test(AccessibilityConnectionPolicy.resolve(false, null) == state.UNKNOWN, "Unknown is not disabled")
    println("ACCESSIBILITY CONNECTION POLICY: $count/$count PASS")
}
