package io.jarvis.mobile.voice

fun main() {
    var assertions = 0
    fun verify(condition: Boolean, message: String) {
        check(condition) { message }
        assertions++
    }
    verify(VoiceListeningNotification.status("Джарвис", false) == "Слушаю «Джарвис»",
        "Ready local listener displays its wake name")
    verify(VoiceListeningNotification.status("Джарвис", true) == "Слушаю «Стоп» или «Джарвис»",
        "Processing listener includes priority STOP")
    verify(VoiceListeningNotification.status("Jarvis", false) == "Слушаю «Jarvis»",
        "Other validated names keep existing behavior")
    verify(VoiceListeningNotification.status("Jarvis", true).contains("Стоп"),
        "STOP is visible while processing")
    verify(VoiceListeningNotification.status("Жарвис", false).contains("Жарвис"),
        "Russian wake alias preserved")
    verify(VoiceListeningNotification.title(true) == "Jarvis Lab · Voice mode",
        "Lab label must not impersonate stable installation")
    verify(VoiceListeningNotification.title(false) == "Jarvis Mobile · Voice mode",
        "Stable notification title unchanged")
    verify(VoiceListeningNotification.status("Джарвис", false) !=
        VoiceListeningNotification.status("Джарвис", true),
        "Processing and idle status are distinguishable")
    println("VOICE LISTENING NOTIFICATION JVM: PASS; assertions=$assertions; Android=NOT_RUN")
}
