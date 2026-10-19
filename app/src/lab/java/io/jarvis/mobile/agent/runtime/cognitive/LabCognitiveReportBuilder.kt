package io.jarvis.mobile.agent.runtime.cognitive

/**
 * Plain-text report builder for the diagnostic screen clipboard button.
 * Pure Kotlin, bounded output, no Android dependencies (JVM-testable).
 */
object LabCognitiveReportBuilder {
    const val MAX_REPORT_CHARS = 12_000
    const val MAX_SCENARIO_LINES = 32

    data class DeviceHeader(
        val model: String,
        val androidRelease: String,
        val sdkInt: Int,
        val applicationId: String,
        val versionName: String,
        val versionCode: Int,
        val buildRef: String
    )

    data class Snapshot(
        val header: DeviceHeader,
        val scenarioLines: List<String>,
        val statsLine: String,
        val stress: LabCognitiveStressRunner.Report?
    )

    fun build(snapshot: Snapshot): String {
        val sb = StringBuilder(1_024)
        sb.appendLine("=== Jarvis Lab Cognitive Report ===")
        sb.appendLine("device=${snapshot.header.model}")
        sb.appendLine("android=${snapshot.header.androidRelease} sdk=${snapshot.header.sdkInt}")
        sb.appendLine("applicationId=${snapshot.header.applicationId}")
        sb.appendLine("versionName=${snapshot.header.versionName} versionCode=${snapshot.header.versionCode}")
        sb.appendLine("buildRef=${snapshot.header.buildRef}")
        sb.appendLine()
        sb.appendLine("--- Scenarios / stats ---")
        val lines = snapshot.scenarioLines.take(MAX_SCENARIO_LINES)
        if (lines.isEmpty()) {
            sb.appendLine("(no scenario results yet)")
        } else {
            for (line in lines) sb.appendLine(line.take(400))
            if (snapshot.scenarioLines.size > MAX_SCENARIO_LINES) {
                sb.appendLine("... truncated scenario lines ...")
            }
        }
        sb.appendLine(snapshot.statsLine.take(400))
        sb.appendLine()
        sb.appendLine("--- Stress test ---")
        val stress = snapshot.stress
        if (stress == null) {
            sb.appendLine("(stress test not run)")
        } else {
            sb.appendLine("verdict=${stress.verdict} wallMs=${stress.wallMs} cycles=${stress.totalCycles}")
            sb.appendLine("dispatch=${stress.androidDispatchCount} staleRejections=${stress.staleRejections}")
            if (stress.abortReason != null) sb.appendLine("abort=${stress.abortReason}")
            sb.appendLine(stress.noteIdenticalRunsNotLeakTest)
            sb.appendLine(
                "memStart heap=${stress.startMemory.heapUsedBytes}/${stress.startMemory.heapMaxBytes} " +
                    "pss=${stress.startMemory.pssBytes}"
            )
            sb.appendLine(
                "memEnd heap=${stress.endMemory.heapUsedBytes}/${stress.endMemory.heapMaxBytes} " +
                    "pss=${stress.endMemory.pssBytes}"
            )
            for (stage in stress.stages) {
                sb.append("stage=").append(stage.kind)
                    .append(" verdict=").append(stage.verdict)
                    .append(" cycles=").append(stage.completedCycles).append('/')
                    .append(stage.plannedCycles)
                val t = stage.timing
                if (t != null) {
                    sb.append(" p50us=").append(t.p50Us)
                        .append(" p95us=").append(t.p95Us)
                        .append(" maxus=").append(t.maxUs)
                        .append(" coldus=").append(t.coldFirstUs)
                        .append(" warmus=").append(t.warmMedianUs)
                }
                sb.append(" heapDelta=").append(stage.heapDeltaBytes)
                    .append(" pssDelta=").append(stage.pssDeltaBytes)
                    .append(" dispatch=").append(stage.androidDispatchCount)
                    .append(" stale=").append(stage.staleRejections)
                if (stage.abortReason != null) sb.append(" abort=").append(stage.abortReason)
                sb.append(" notes=").append(stage.notes.take(200))
                sb.appendLine()
            }
        }
        sb.appendLine("=== end ===")
        val text = sb.toString()
        return if (text.length <= MAX_REPORT_CHARS) text
        else text.substring(0, MAX_REPORT_CHARS - 32) + "\n... REPORT_TRUNCATED ...\n"
    }
}
