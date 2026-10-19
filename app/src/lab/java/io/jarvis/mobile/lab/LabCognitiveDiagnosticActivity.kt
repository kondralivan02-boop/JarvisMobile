package io.jarvis.mobile.lab

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.jarvis.mobile.BuildConfig
import io.jarvis.mobile.agent.runtime.cognitive.LabCognitiveDiagnostics

/**
 * Lab cognitive diagnostic screen (src/lab). Typed scenarios only; no
 * ActionEngine, network, or new permissions. When built as the standalone
 * diagnosticsLab variant, APPLICATION_ID must be io.jarvis.mobile.diagnostics.lab.
 */
class LabCognitiveDiagnosticActivity : Activity() {
    private lateinit var report: TextView
    private lateinit var statsView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.COGNITIVE_DIAGNOSTICS_STANDALONE) {
            check(BuildConfig.APPLICATION_ID == "io.jarvis.mobile.diagnostics.lab") {
                "STANDALONE_DIAGNOSTICS_WRONG_APPLICATION_ID=${BuildConfig.APPLICATION_ID}"
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 22, 26))
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(TextView(this).apply {
            text = "Jarvis Lab — когнитивная диагностика"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = "Изолированный цикл. Без Android dispatch, сети и фоновых моделей."
            setTextColor(Color.rgb(180, 190, 200))
            textSize = 13f
            setPadding(0, 0, 0, dp(12))
        })

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        buttons.addView(actionButton("Запустить все сценарии") { runAll() })
        buttons.addView(actionButton("Полный цикл") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.FULL_CYCLE))
        })
        buttons.addView(actionButton("Attention IGNORE") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.ATTENTION_IGNORE))
        })
        buttons.addView(actionButton("Meaning / clarification") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.MEANING_CLARIFICATION))
        })
        buttons.addView(actionButton("Reasoning plan") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.REASONING_PLAN))
        })
        buttons.addView(actionButton("Ownership bind") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.OWNERSHIP_BIND))
        })
        buttons.addView(actionButton("Ownership rebind") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.OWNERSHIP_REBIND))
        })
        buttons.addView(actionButton("Feedback review") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.FEEDBACK_REVIEW))
        })
        buttons.addView(actionButton("STOP") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.STOP))
        })
        buttons.addView(actionButton("Cancel during reasoning") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.CANCEL_DURING_REASONING))
        })
        buttons.addView(actionButton("Duplicate / replay") {
            show(LabCognitiveDiagnostics.run(LabCognitiveDiagnostics.Scenario.DUPLICATE_EVENT))
        })
        buttons.addView(actionButton("Очистить состояние") {
            LabCognitiveDiagnostics.clear()
            report.text = "Диагностическое состояние очищено."
            refreshStats()
        })
        root.addView(buttons)

        statsView = TextView(this).apply {
            setTextColor(Color.rgb(160, 200, 170))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(12), 0, dp(8))
        }
        root.addView(statsView)

        report = TextView(this).apply {
            setTextColor(Color.rgb(220, 220, 220))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply {
            addView(report)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(scroll)
        setContentView(root)
        refreshStats()
        report.text = "Выберите сценарий. PASS/FAIL и причины появятся здесь."
    }

    private fun runAll() {
        val results = LabCognitiveDiagnostics.runAll()
        val body = StringBuilder()
        var pass = 0
        for (r in results) {
            if (r.verdict == LabCognitiveDiagnostics.Verdict.PASS) pass++
            body.append(format(r)).append('\n')
        }
        body.append("Итого: ").append(pass).append('/').append(results.size).append(" PASS\n")
        body.append("androidDispatchCount=").append(LabCognitiveDiagnostics.stats().androidDispatchCount)
        report.text = body.toString()
        refreshStats()
    }

    private fun show(result: LabCognitiveDiagnostics.Result) {
        report.text = format(result)
        refreshStats()
    }

    private fun format(r: LabCognitiveDiagnostics.Result): String {
        val sb = StringBuilder()
        sb.append(r.verdict).append(' ').append(r.scenario).append('\n')
        if (r.rejectionReason != null) sb.append("reason=").append(r.rejectionReason).append('\n')
        sb.append("cycleStage=").append(r.cycleStage).append(" attention=").append(r.attention).append('\n')
        sb.append("reasoning=").append(r.reasoningInvoked)
            .append(" ownershipLive=").append(r.ownershipLive).append('\n')
        sb.append("fullMs=").append(r.fullDurationMs)
            .append(" dispatch=").append(r.androidDispatchCount).append('\n')
        for (t in r.stageTimings) {
            sb.append("  ").append(t.stage).append('=').append(t.durationMs).append("ms\n")
        }
        sb.append(r.notes)
        return sb.toString()
    }

    private fun refreshStats() {
        val s = LabCognitiveDiagnostics.stats()
        statsView.text = "stats runs=${s.runCount} errors=${s.errorCount} " +
            "procMs=${s.processingTimeMs} mem=${s.memoryUsedBytes} " +
            "dispatch=${s.androidDispatchCount} hist=${s.historySize}/${LabCognitiveDiagnostics.MAX_HISTORY}"
    }

    private fun actionButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener { onClick() }
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
        ).toInt()
}
