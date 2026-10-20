package io.jarvis.mobile.diagnostics

class RuntimeDiagnostics(context: android.content.Context) {
    fun recordVoiceSuccess() = Unit
    fun recordVoiceError(error: Int) = Unit
}
object VoiceDiagnosticSession {
    enum class Source { ONE_SHOT }
    fun recordSpeech(source: Source, hypotheses: List<String>, scores: FloatArray?, onDevice: Boolean?) = Unit
}
