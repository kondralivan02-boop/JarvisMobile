package io.jarvis.mobile.diagnostics

fun main() {
    VoiceDiagnosticSession.cancel()
    VoiceDiagnosticSession.recordSpeech(
        VoiceDiagnosticSession.Source.FOREGROUND,
        listOf("не должно сохраниться"), null, true
    )
    check(!VoiceDiagnosticSession.isActive())
    check(!VoiceDiagnosticSession.finishAndConsume().contains("не должно сохраниться"))

    VoiceDiagnosticSession.begin()
    check(VoiceDiagnosticSession.isActive())
    VoiceDiagnosticSession.recordSpeech(
        VoiceDiagnosticSession.Source.FOREGROUND,
        listOf("Джарвис, выключи фонарик", "жарвис выключи фонарик"),
        floatArrayOf(0.8f, 0.3f),
        true
    )
    VoiceDiagnosticSession.recordRoute(9L, "выключи фонарик", true)
    VoiceDiagnosticSession.recordStage(
        VoiceDiagnosticSession.Stage.ACTION_RESULT, "action=SetFlashlight evidence=STATE_CONFIRMED"
    )
    val report = VoiceDiagnosticSession.finishAndConsume()
    check(report.contains("Джарвис, выключи фонарик"))
    check(report.contains("rank=2"))
    check(report.contains("confidence=0.8"))
    check(report.contains("route=LOCAL"))
    check(report.contains("STATE_CONFIRMED"))
    check(!VoiceDiagnosticSession.isActive())
    check(!VoiceDiagnosticSession.hasReport())
    check(!VoiceDiagnosticSession.finishAndConsume().contains("Джарвис"))

    VoiceDiagnosticSession.begin()
    VoiceDiagnosticSession.recordSpeech(
        VoiceDiagnosticSession.Source.FOREGROUND,
        listOf("проверка после двух минут"), null, false
    )
    VoiceDiagnosticSession.expireCaptureForTest()
    check(!VoiceDiagnosticSession.isActive())
    check(VoiceDiagnosticSession.hasReport())
    val lateReport = VoiceDiagnosticSession.finishAndConsume()
    check(lateReport.contains("проверка после двух минут"))
    check(lateReport.contains("CAPTURE_STOPPED"))
    VoiceDiagnosticSession.begin()
    VoiceDiagnosticSession.recordSpeech(
        VoiceDiagnosticSession.Source.FOREGROUND,
        listOf("не должно оставаться после срока"), null, false
    )
    VoiceDiagnosticSession.expireReportForTest()
    check(!VoiceDiagnosticSession.hasReport())
    check(!VoiceDiagnosticSession.finishAndConsume().contains("не должно оставаться после срока"))

    VoiceDiagnosticSession.begin()
    repeat(100) {
        VoiceDiagnosticSession.recordStage(VoiceDiagnosticSession.Stage.PLANNER_ROUND, "round=$it")
    }
    val bounded = VoiceDiagnosticSession.finishAndConsume()
    check(bounded.lines().size <= 56)
    check(!bounded.contains("round=0"))
    check(bounded.contains("round=99"))
    VoiceDiagnosticSession.begin()
    VoiceDiagnosticSession.recordSpeech(
        VoiceDiagnosticSession.Source.ONE_SHOT,
        listOf("PRIVATE EXAMPLE"), null, null
    )
    VoiceDiagnosticSession.cancel()
    check(!VoiceDiagnosticSession.finishAndConsume().contains("PRIVATE EXAMPLE"))
    println("VoiceDiagnosticSessionTest PASS: opt-in, alternatives, bounds, capture expiry, retention expiry, consume, cancel")
}
