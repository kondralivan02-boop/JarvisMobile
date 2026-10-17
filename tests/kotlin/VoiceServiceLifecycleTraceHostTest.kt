package io.jarvis.mobile.voice

import android.content.Context
import android.content.SharedPreferences
import io.jarvis.mobile.BuildConfig

private class MemoryPrefs : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue
    override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: defValue
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        override fun putInt(key: String, value: Int): SharedPreferences.Editor { pending[key] = value; return this }
        override fun putString(key: String, value: String?): SharedPreferences.Editor { pending[key] = value; return this }
        override fun commit(): Boolean { values.putAll(pending); return true }
    }
}
private class MemoryContext(private val db: MutableMap<String, MemoryPrefs>) : Context() {
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = db.getOrPut(name) { MemoryPrefs() }
}

fun main() {
    var checks = 0
    fun verify(value: Boolean, name: String) { check(value) { name }; checks++ }
    val db = mutableMapOf<String, MemoryPrefs>()
    val original = MemoryContext(db)
    verify(VoiceServiceLifecycleTrace.diagnostic(original).contains("foreground_ready=0"), "Initial counters zero")
    VoiceServiceLifecycleTrace.record(original, VoiceServiceLifecycleCounters.Event.FOREGROUND_READY)
    VoiceServiceLifecycleTrace.record(original, VoiceServiceLifecycleCounters.Event.RECENTS_REMOVED, wasRunning = true)
    val reopened = MemoryContext(db)
    val afterSwipe = VoiceServiceLifecycleTrace.diagnostic(reopened)
    verify(afterSwipe.contains("foreground_ready=1"), "Foreground ready persisted")
    verify(afterSwipe.contains("recents_removed=1"), "Swipe persisted")
    verify(afterSwipe.contains("recents_while_running=1"), "Running flag persisted")
    verify(afterSwipe.contains("explicit_stops=0"), "Swipe not mistaken for STOP")
    verify(afterSwipe.contains("destroyed=0"), "Swipe not mistaken for destruction")
    VoiceServiceLifecycleTrace.record(reopened, VoiceServiceLifecycleCounters.Event.SERVICE_DESTROYED)
    val afterDestroy = VoiceServiceLifecycleTrace.diagnostic(original)
    verify(afterDestroy.contains("destroyed=1"), "Destroy persisted after new Activity")
    VoiceServiceLifecycleTrace.record(reopened, VoiceServiceLifecycleCounters.Event.FOREGROUND_READY)
    verify(VoiceServiceLifecycleTrace.diagnostic(original).contains("foreground_ready=2"), "Reopen separate start")
    VoiceServiceLifecycleTrace.record(reopened, VoiceServiceLifecycleCounters.Event.EXPLICIT_STOP)
    verify(VoiceServiceLifecycleTrace.diagnostic(original).contains("explicit_stops=1"), "STOP persisted")
    BuildConfig.APPLICATION_ID = "io.jarvis.mobile"
    VoiceServiceLifecycleTrace.record(original, VoiceServiceLifecycleCounters.Event.FOREGROUND_REJECTED)
    verify(VoiceServiceLifecycleTrace.diagnostic(original) == "lab-only", "Stable UI not exposed")
    BuildConfig.APPLICATION_ID = "io.jarvis.mobile.lab"
    verify(VoiceServiceLifecycleTrace.diagnostic(original).contains("foreground_rejected=0"), "Stable cannot write counters")
    verify(!VoiceServiceLifecycleTrace.diagnostic(original).contains("token"), "No sensitive payload")
    println("VOICE SERVICE LIFECYCLE TRACE HOST: PASS; assertions=$checks; android=STUBS")
}
