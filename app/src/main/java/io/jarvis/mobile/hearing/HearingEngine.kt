package io.jarvis.mobile.hearing

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Implementations run only on the engine worker. PCM never leaves this process. */
interface HearingBackend : AutoCloseable {
    fun begin()
    fun accept(frame: ShortArray): ShortArray?
    fun speechActive(): Boolean = false
    fun decode(segment: ShortArray): String
    fun reset()
}

/** One bounded utterance per turn; native models are reused until service destruction. */
class HearingEngine(private val sourceFactory: () -> PcmSource, private val backendFactory: () -> HearingBackend,
    private val onSpeechActivity: (Boolean) -> Unit = {}, private val onRecognizing: () -> Unit = {},
    private val onBackendReady: () -> Unit = {}, private val onCaptureStarted: () -> Unit = {},
    private val onFirstPcmFrame: () -> Unit = {}) : AutoCloseable {
    data class Result(val text: String, val error: Boolean, val cancelled: Boolean,
        val samples: Int, val loadMs: Long, val decodeMs: Long)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "jarvis-local-asr").apply { isDaemon=true } }
    private val stopper = Executors.newSingleThreadScheduledExecutor { Thread(it, "jarvis-local-stop").apply { isDaemon=true } }
    private val generation = AtomicLong()
    @Volatile private var closed=false
    @Volatile private var busy=false
    @Volatile private var source: PcmSource?=null
    private var backend: HearingBackend?=null
    fun isBusy()=busy

    @Synchronized fun start(timeoutMs: Long=30_000, callback: (Result)->Unit): Boolean {
        require(timeoutMs in 1..30_000)
        if(closed || busy || !PcmCapture.acquireMicrophone()) return false
        busy=true
        val epoch=generation.incrementAndGet()
        worker.execute {
            var samples=0;var failed=false;var loadMs=0L;var decodeMs=0L;var text=""
            var segment:ShortArray?=null
            var reportedSpeech=false
            val frame=ShortArray(512)
            var timer:java.util.concurrent.ScheduledFuture<*>?=null
            try {
                val start=System.nanoTime()
                if(backend==null && generation.get()==epoch) backend=backendFactory()
                loadMs=(System.nanoTime()-start)/1_000_000
                if(generation.get()==epoch) {
                    val decoder=checkNotNull(backend)
                    decoder.begin()
                    if(generation.get()==epoch) onBackendReady()
                    val s=sourceFactory();source=s
                    if(generation.get()==epoch) {
                        s.start()
                        if(generation.get()==epoch) onCaptureStarted()
                        timer=stopper.schedule({
                            generation.compareAndSet(epoch,epoch+1)
                            runCatching { s.stop() }
                        },timeoutMs,TimeUnit.MILLISECONDS)
                        var filled=0
                        while(generation.get()==epoch && segment==null) {
                            // Android source normally fills a frame; accumulate short reads safely.
                            val chunk=ShortArray(512-filled)
                            try {
                                val n=s.read(chunk)
                                if(n<=0 || n>chunk.size) {
                                    if(generation.get()==epoch) failed=true
                                    break
                                }
                                if(samples==0 && generation.get()==epoch) onFirstPcmFrame()
                                chunk.copyInto(frame,filled,0,n);filled+=n;samples+=n
                                if(filled==512 && generation.get()==epoch) {
                                    segment=decoder.accept(frame);frame.fill(0);filled=0
                                    if(generation.get()==epoch) {
                                        val active=decoder.speechActive()
                                        if(active!=reportedSpeech) { reportedSpeech=active;onSpeechActivity(active) }
                                    }
                                }
                            } finally { chunk.fill(0) }
                        }
                    }
                }
            } catch(_:Exception) { failed=true }
              catch(_:LinkageError) { failed=true }
            finally {
                timer?.cancel(false)
                source?.let { runCatching { it.stop() };runCatching { it.close() } }
                source=null;frame.fill(0)
                PcmCapture.releaseMicrophone()
                onSpeechActivity(false)
            }
            // The capture is released before potentially expensive decoding, TTS or fallback.
            try {
                if(!failed && generation.get()==epoch && segment!=null) {
                    onRecognizing()
                    val start=System.nanoTime()
                    text=checkNotNull(backend).decode(segment!!).trim()
                    decodeMs=(System.nanoTime()-start)/1_000_000
                }
            } catch(_:Exception) { failed=true }
              catch(_:LinkageError) { failed=true }
            finally {
                segment?.fill(0)
                runCatching { backend?.reset() }
                val cancelled=generation.get()!=epoch
                if(cancelled || failed) text=""
                busy=false
                if(!closed) callback(Result(text,failed,cancelled,samples,loadMs,decodeMs))
            }
        }
        return true
    }
    @Synchronized fun cancel() {
        generation.incrementAndGet()
        val captured=source
        if(!closed) stopper.execute { runCatching { captured?.stop() } }
    }
    @Synchronized override fun close() {
        if(closed) return
        cancel();closed=true
        worker.execute { runCatching { backend?.close() };backend=null }
        worker.shutdown();stopper.shutdown()
    }
}
