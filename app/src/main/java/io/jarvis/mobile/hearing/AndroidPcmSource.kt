package io.jarvis.mobile.hearing

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import io.jarvis.mobile.BuildConfig

class AndroidPcmSource(private val context: android.content.Context) : PcmSource {
    // Lab-only passive evidence. Stable does not enable experimental microphone telemetry.
    private val traceEnabled = BuildConfig.APPLICATION_ID.endsWith(".lab")
    private var readsUntilSilenceProbe = 0
    private val record: AudioRecord

    init {
        if (traceEnabled) CaptureHealthTrace.opening()
        try {
            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED)
                throw SecurityException("Microphone permission required")
            val minimum = AudioRecord.getMinBufferSize(
                16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            check(minimum > 0 && minimum <= 262144) { "Unsupported bounded PCM configuration" }
            record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 1280)
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                error("AudioRecord initialization failed")
            }
        } catch (error: Throwable) {
            if (traceEnabled) CaptureHealthTrace.failure(-1001) // creation/permission failure
            throw error
        }
    }

    override fun start() {
        try {
            if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED)
                throw SecurityException("Microphone permission required")
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                "AudioRecord did not enter recording state"
            }
            if (traceEnabled) {
                CaptureHealthTrace.recording()
                probeClientSilencing()
            }
        } catch (error: Throwable) {
            if (traceEnabled) CaptureHealthTrace.failure(-1002) // AudioRecord.start failed
            throw error
        }
    }

    // API 29+: a positive silencing report is stronger evidence than zero PCM.
    // A null/missing configuration remains UNKNOWN. No permission changes.
    private fun probeClientSilencing() {
        if (!traceEnabled || Build.VERSION.SDK_INT < 29) return
        runCatching { record.activeRecordingConfiguration?.isClientSilenced }
            .getOrNull()?.let { CaptureHealthTrace.clientSilenced(it) }
    }

    override fun read(buffer: ShortArray): Int {
        val n = try {
            record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
        } catch (error: Throwable) {
            if (traceEnabled) CaptureHealthTrace.failure(-1003) // exception in read()
            throw error
        }
        if (traceEnabled) {
            if (n > 0) {
                var hasNonzero = false
                for (i in 0 until n) {
                    if (buffer[i].toInt() != 0) { hasNonzero = true; break }
                }
                CaptureHealthTrace.read(n, hasNonzero)
                readsUntilSilenceProbe++
                if (readsUntilSilenceProbe >= 16) {
                    readsUntilSilenceProbe = 0
                    probeClientSilencing()
                }
            } else if (n < 0) {
                CaptureHealthTrace.failure(n) // includes AudioRecord.ERROR_DEAD_OBJECT
            }
        }
        return n
    }

    override fun stop() {
        try {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
        } finally {
            if (traceEnabled) CaptureHealthTrace.stopped()
        }
    }

    override fun close() {
        try { record.release() }
        finally { if (traceEnabled) CaptureHealthTrace.closed() }
    }
}
