package io.jarvis.mobile.agent.runtime

/**
 * Nearest-rank percentile of an already sorted bounded set of task durations.
 * Uses the upper observation when the requested rank falls between samples.
 * This reports observed latency rather than interpolating unmeasured values.
 */
internal object TaskLatencyPercentile {
    fun nearestRank(sortedMs: List<Long>, numerator: Int, denominator: Int): Long {
        require(sortedMs.isNotEmpty()) { "Latency sample must not be empty" }
        require(denominator > 0 && numerator in 1..denominator) { "Invalid percentile" }
        val rank = ((sortedMs.size.toLong() * numerator + denominator - 1L) / denominator).toInt()
        return sortedMs[rank - 1]
    }
}
