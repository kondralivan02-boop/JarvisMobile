package io.jarvis.mobile.voice

import io.jarvis.mobile.voice.LabWakeStandbyPolicy as P

fun main() {
    var checks = 0
    fun assertThat(value: Boolean, why: String) {
        check(value) { why }
        checks++
    }
    val user = P.StartOrigin.EXPLICIT_USER
    val restart = P.StartOrigin.ANDROID_STICKY_RESTART

    assertThat(P.allowStart(true, false, false, user), "Lab manual start remains available")
    assertThat(P.allowStart(true, true, false, user), "Recovery not needed for manual start")
    assertThat(P.allowStart(false, false, false, user), "Stable app manual start remains unchanged")
    assertThat(!P.allowStart(true, false, true, restart), "Recovery must default off")
    assertThat(!P.allowStart(true, true, false, restart), "Consent is not enough without explicit arming")
    assertThat(P.allowStart(true, true, true, restart), "Explicitly armed Lab may request OS restart")
    assertThat(!P.allowStart(false, true, true, restart), "Stable app may not sticky-restart")
    assertThat(!P.allowStart(true, false, false, restart), "Null Intent must not autoarm")

    assertThat(P.keepStarted(true, true, true, true), "Armed running Lab returns sticky")
    assertThat(!P.keepStarted(true, true, true, false), "Stopped service must not be sticky")
    assertThat(!P.keepStarted(true, false, true, true), "Turning off recovery removes sticky policy")
    assertThat(!P.keepStarted(true, true, false, true), "Explicit STOP removes restart authorization")
    assertThat(!P.keepStarted(false, true, true, true), "Stable app retains nonsticky behavior")

    assertThat(!P.preloadCloudCatalog(true, false), "No unsolicited cloud in Lab standby")
    assertThat(!P.preloadCloudCatalog(true, true), "Local-only Lab remains offline")
    assertThat(P.preloadCloudCatalog(false, false), "Existing stable app behavior unchanged")
    assertThat(!P.preloadCloudCatalog(false, true), "Local-only always blocks unsolicited fetch")
    println("LAB WAKE STANDBY JVM: PASS; assertions=$checks; android=NOT_RUN")
}
