package io.jarvis.mobile.voice

fun main() {
    var n = 0
    fun expect(value: Boolean, why: String) { check(value) { why }; n++ }
    expect(LabMicrophonePrivacyGate.mayCapture(true, false), "Normal Lab start is permitted")
    expect(!LabMicrophonePrivacyGate.mayCapture(true, true), "Muted Lab blocks a new turn")
    expect(!LabMicrophonePrivacyGate.mayCapture(true, true), "Muted Lab blocks repeated start")
    expect(LabMicrophonePrivacyGate.mayCapture(false, true), "Stable variant is unaffected")
    expect(LabMicrophonePrivacyGate.PREFERENCES == "hearing", "Persistent Lab hearing prefs")
    expect(LabMicrophonePrivacyGate.MUTED_KEY.isNotBlank(), "Explicit privacy preference key")
    println("LAB MICROPHONE PRIVACY: $n/$n PASS")
}
