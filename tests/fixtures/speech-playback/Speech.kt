package android.speech

import android.os.Bundle
interface RecognitionListener {
    fun onReadyForSpeech(params: Bundle?)
    fun onBeginningOfSpeech()
    fun onRmsChanged(rmsdB: Float)
    fun onBufferReceived(buffer: ByteArray?)
    fun onEndOfSpeech()
    fun onError(error: Int)
    fun onEvent(eventType: Int, params: Bundle?)
    fun onPartialResults(partialResults: Bundle?)
    fun onResults(results: Bundle?)
}
class SpeechRecognizer {
    lateinit var listener: RecognitionListener
    var starts = 0
    fun setRecognitionListener(value: RecognitionListener) { listener = value }
    fun startListening(intent: android.content.Intent) { starts++ }
    fun cancel() = Unit
    fun destroy() = Unit
    companion object {
        lateinit var latest: SpeechRecognizer
        fun createSpeechRecognizer(context: android.content.Context) = SpeechRecognizer().also { latest = it }
        const val ERROR_CLIENT = 5; const val ERROR_NO_MATCH = 7
        const val RESULTS_RECOGNITION = "results"; const val CONFIDENCE_SCORES = "confidence"
    }
}
object RecognizerIntent {
    const val ACTION_RECOGNIZE_SPEECH = "recognize"; const val EXTRA_LANGUAGE_MODEL = "model"
    const val LANGUAGE_MODEL_FREE_FORM = "free"; const val EXTRA_LANGUAGE = "language"; const val EXTRA_PARTIAL_RESULTS = "partial"
}
