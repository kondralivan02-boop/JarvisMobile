package io.jarvis.mobile.agent.runtime

fun main() {
    var assertions = 0
    fun verify(actual: Long, expected: Long, label: String) {
        check(actual == expected) { "$label: expected $expected, got $actual" }
        assertions++
    }
    fun p50(samples: List<Long>) = TaskLatencyPercentile.nearestRank(samples.sorted(), 1, 2)
    fun p90(samples: List<Long>) = TaskLatencyPercentile.nearestRank(samples.sorted(), 9, 10)
    verify(p50(listOf(204)), 204, "single sample median")
    verify(p90(listOf(204)), 204, "single sample p90")
    verify(p50(listOf(172, 509)), 172, "two sample lower median")
    verify(p90(listOf(172, 509)), 509, "two sample upper-tail")
    // Device diagnostic 2026-10-17, three terminal CLOUD tasks.
    val cloud = listOf(4_099L, 8_434L, 3_990L)
    verify(p50(cloud), 4_099, "cloud median")
    verify(p90(cloud), 8_434, "cloud p90 must not report the median")
    // Device diagnostic 2026-10-17, seven terminal LOCAL tasks.
    val local = listOf(301L, 178L, 203L, 172L, 204L, 509L, 425L)
    verify(p50(local), 204, "local median")
    verify(p90(local), 509, "local p90 must include the slowest of seven")
    verify(p50(listOf(100L, 200L, 300L, 400L)), 200, "even sample median")
    verify(p90(listOf(100L, 200L, 300L, 400L)), 400, "even sample p90")
    verify(p90((1L..10L).toList()), 9, "ten sample p90")
    verify(p90((1L..11L).toList()), 10, "eleven sample p90")
    verify(p50(listOf(7L, 7L, 7L)), 7, "ties")
    verify(TaskLatencyPercentile.nearestRank((1L..10L).toList(), 10, 10), 10, "100th percentile")
    verify(TaskLatencyPercentile.nearestRank((1L..10L).toList(), 1, 10), 1, "10th percentile")
    fun rejects(body: () -> Long) {
        check(runCatching(body).exceptionOrNull() is IllegalArgumentException)
        assertions++
    }
    rejects { TaskLatencyPercentile.nearestRank(emptyList(), 9, 10) }
    rejects { TaskLatencyPercentile.nearestRank(listOf(1L), 9, 0) }
    rejects { TaskLatencyPercentile.nearestRank(listOf(1L), 0, 10) }
    rejects { TaskLatencyPercentile.nearestRank(listOf(1L), 11, 10) }
    println("TASK LATENCY PERCENTILE JVM: PASS; assertions=$assertions")
}
