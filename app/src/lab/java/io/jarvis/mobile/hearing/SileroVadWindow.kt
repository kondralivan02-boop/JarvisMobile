package io.jarvis.mobile.hearing

/** Silero v5.1 requires exactly 512 new PCM samples plus 64 retained samples. */
internal object SileroVadWindow {
    const val FRAME_SAMPLES = 512
    const val CONTEXT_SAMPLES = 64
    const val WINDOW_SAMPLES = FRAME_SAMPLES + CONTEXT_SAMPLES

    /** Reject malformed frames before VAD inference or any context mutation. */
    fun prepare(frame: ShortArray, context: FloatArray): FloatArray {
        require(frame.size == FRAME_SAMPLES) { "SILERO_VAD_FRAME_SIZE" }
        require(context.size == CONTEXT_SAMPLES) { "SILERO_VAD_CONTEXT_SIZE" }
        return FloatArray(WINDOW_SAMPLES).also { window ->
            context.copyInto(window)
            for (i in frame.indices) window[i + CONTEXT_SAMPLES] = frame[i] / 32768f
        }
    }

    /** Persist the final 64 actual samples, not zero-padded input. */
    fun advance(window: FloatArray, context: FloatArray) {
        require(window.size == WINDOW_SAMPLES && context.size == CONTEXT_SAMPLES) {
            "SILERO_VAD_CONTEXT_SIZE"
        }
        window.copyInto(context, 0, FRAME_SAMPLES, WINDOW_SAMPLES)
    }
}
