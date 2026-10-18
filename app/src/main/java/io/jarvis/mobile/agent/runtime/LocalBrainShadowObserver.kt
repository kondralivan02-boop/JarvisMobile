package io.jarvis.mobile.agent.runtime

/** Optional bounded asynchronous observer; never supplies a routing or execution result. */
object LocalBrainShadowObserver {
    fun interface Sink { fun enqueue(text:String, epoch:Long, active:()->Boolean) }
    // Atomically bind a sink to its registration identity.
    private class Registration(val sink: Sink?)
    private val registration = java.util.concurrent.atomic.AtomicReference(Registration(null))
    private val latest = java.util.concurrent.atomic.AtomicLong()

    fun install(observer: Sink?) {
        registration.set(Registration(observer))
        latest.incrementAndGet()
    }

    fun observe(text: String, epoch: Long, active: () -> Boolean) {
        if (text.isBlank() || text.length > 128) return
        val captured = registration.get()
        val observer = captured.sink ?: return
        val request = latest.incrementAndGet()
        // A disabled or replaced observer cannot enqueue a new shadow request.
        runCatching {
            if (active() && registration.get() === captured) {
                observer.enqueue(text, epoch) {
                    registration.get() === captured && request == latest.get() && active()
                }
            }
        }
    }
}
