package io.jarvis.cell.runtimegate

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle

/** Optional automation of the same real Android suite as the user-facing app. */
class CellRuntimeInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val report = CellRuntimeSuite(targetContext).run()
        val ok = report.failed == 0 && report.passed == 7
        finish(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("stream", report.text)
            putInt("cell_pass", report.passed)
            putInt("cell_fail", report.failed)
            putString("cell_status", if (ok) "PASS" else "FAIL")
            putString("cell_source", "a0f809afad99e8a3098df7eda86985d0afedca03")
        })
    }
}
