package io.jarvis.mobile.agent.runtime

/** Optional bounded asynchronous observer; never supplies a routing or execution result. */
object LocalBrainShadowObserver {
    fun interface Sink { fun enqueue(text:String, epoch:Long, active:()->Boolean) }
    @Volatile private var sink: Sink? = null
    private val latest=java.util.concurrent.atomic.AtomicLong()
    fun install(observer:Sink?) { latest.incrementAndGet();sink=observer }
    fun observe(text:String, epoch:Long, active:()->Boolean) {
        val observer=sink ?: return
        if(text.isBlank() || text.length>128) return
        val request=latest.incrementAndGet()
        // A broken optional model must never change the existing command route.
        runCatching { if(active()) observer.enqueue(text,epoch) { request==latest.get() && active() } }
    }
}
