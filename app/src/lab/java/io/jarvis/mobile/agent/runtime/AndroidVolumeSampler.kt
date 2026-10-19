package io.jarvis.mobile.agent.runtime

import android.content.Context
import android.media.AudioManager

/**
 * Э3.1b-FIX — private read-only Android volume sampler.
 *
 * **Public API accepts only [Context].** The AudioManager read thunk is created
 * inside this object and registered via [CognitiveShadowPort.registerRuntimeOwnedAndroidVolumeRead].
 * Foreign callers cannot pass an arbitrary reader through
 * [CognitiveShadowPort.RuntimePlatformVolumeBind.attach] (always FORBIDDEN).
 *
 * Binding does **not** open the trusted path ([factEligible] stays false).
 * No new Android permissions. Not compiled into the host JVM shadow suite.
 * Not wired into ActionEngine / OwnerGate / NeuroVoice.
 *
 * The read thunk is invoked **outside** providerGate (see port sample path).
 */
object AndroidVolumeSampler {
    @Volatile private var appContext: Context? = null

    fun bind(context: Context): String {
        val app = context.applicationContext
        appContext = app
        // Reader created here — not caller-supplied. Public attach(reader) is closed.
        return CognitiveShadowPort.registerRuntimeOwnedAndroidVolumeRead {
            readMusicVolume(app)
        }
    }

    fun unbind(): String {
        appContext = null
        return CognitiveShadowPort.RuntimePlatformVolumeBind.detach()
    }

    fun isBound(): Boolean = appContext != null

    private fun readMusicVolume(ctx: Context): Pair<Int, Int>? {
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return null
        val first = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val second = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (maximum <= 0 || first != second || first !in 0..maximum) return null
        return first to maximum
    }
}
