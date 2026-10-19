package io.jarvis.mobile.agent.runtime

import android.content.Context
import android.media.AudioManager

/**
 * Э3.1b — private read-only Android volume sampler.
 *
 * Reads STREAM_MUSIC via [AudioManager.getStreamVolume]/[AudioManager.getStreamMaxVolume]
 * using a [Context] supplied at [bind]. No new Android permissions. Binding goes through
 * [CognitiveShadowPort.RuntimePlatformVolumeBind] and does **not** open the trusted path
 * ([factEligible] stays false until a separate owner decision).
 *
 * Not compiled into the host JVM shadow suite (no Android SDK on that path). JVM stubs
 * must never be presented as Android reads.
 *
 * Not wired into ActionEngine / OwnerGate / NeuroVoice. Call [bind] only from an
 * explicit lab/Android entry the owner chooses.
 */
object AndroidVolumeSampler {
    @Volatile private var appContext: Context? = null

    private val reader = CognitiveShadowPort.PlatformVolumeReader {
        val ctx = appContext ?: return@PlatformVolumeReader null
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return@PlatformVolumeReader null
        val first = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val second = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (maximum <= 0 || first != second || first !in 0..maximum) null
        else first to maximum
    }

    fun bind(context: Context): String {
        appContext = context.applicationContext
        return CognitiveShadowPort.RuntimePlatformVolumeBind.attach(reader)
    }

    fun unbind(): String {
        appContext = null
        return CognitiveShadowPort.RuntimePlatformVolumeBind.detach()
    }

    fun isBound(): Boolean = appContext != null
}
