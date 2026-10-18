package io.jarvis.mobile.accessibility

fun main() {
    var n = 0
    fun verify(ok: Boolean, name: String) { check(ok) { name }; n++ }
    val p = JarvisOutsideActionIndicatorPolicy
    val visible = { lab: Boolean, connected: Boolean, on: Boolean, unlocked: Boolean, target: String?, phase: JarvisOutsideActionIndicatorPolicy.Activity ->
        p.shouldShow(lab, connected, on, unlocked, target, "io.jarvis.mobile.lab", phase)
    }
    verify(visible(true, true, true, true, "com.android.settings", p.Activity.PLANNING), "Planning outside Jarvis")
    verify(visible(true, true, true, true, "com.sec.android.app.camera", p.Activity.DISPATCHING), "Action outside Jarvis")
    verify(!visible(false, true, true, true, "com.android.settings", p.Activity.DISPATCHING), "Stable app unchanged")
    verify(!visible(true, false, true, true, "com.android.settings", p.Activity.DISPATCHING), "Accessibility unavailable")
    verify(!visible(true, true, false, true, "com.android.settings", p.Activity.DISPATCHING), "Screen off")
    verify(!visible(true, true, true, false, "com.android.settings", p.Activity.DISPATCHING), "Keyguard locked")
    verify(!visible(true, true, true, true, "io.jarvis.mobile.lab", p.Activity.DISPATCHING), "Inside Jarvis")
    verify(!visible(true, true, true, true, null, p.Activity.DISPATCHING), "Unknown foreground package")
    verify(!visible(true, true, true, true, "", p.Activity.DISPATCHING), "Blank package")
    verify(!visible(true, true, true, true, "com.android.settings", p.Activity.NONE), "No fabricated activity")
    verify(p.label(p.Activity.PLANNING) == "JARVIS · ОБРАБАТЫВАЕТ", "Planning is not action")
    verify(p.label(p.Activity.DISPATCHING) == "JARVIS · ДЕЙСТВИЕ", "Dispatch does not claim success")
    verify(p.label(p.Activity.NONE) == null, "Idle not labelled")
    println("LAB OUTSIDE ACTION INDICATOR POLICY: $n/$n PASS")
}
