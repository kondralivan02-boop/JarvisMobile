package io.jarvis.mobile.cell07

/**
 * Protects Jarvis from receiving stale CELL context.
 *
 * A context request captures the current generation.
 * If CELL is disabled, deleted or wiped, the generation changes
 * and previous results become invalid.
 */
class MemoryContextGenerationGuard(
    private var generation: Long = 0L
) : MemoryBridgeLifecycle {

    private var state: MemoryState = MemoryState.ON

    override fun currentGeneration(): Long = generation

    override fun isContextAvailable(): Boolean {
        return state == MemoryState.ON
    }

    override fun invalidateContext() {
        generation++
    }

    fun disable() {
        state = MemoryState.OFF
        invalidateContext()
    }

    fun beginDelete() {
        state = MemoryState.DELETING
        invalidateContext()
    }

    fun enable() {
        state = MemoryState.ON
    }

    fun isGenerationValid(requestGeneration: Long): Boolean {
        return requestGeneration == generation && isContextAvailable()
    }
}
