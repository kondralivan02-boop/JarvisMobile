package io.jarvis.cell07.storagegate
import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
class StorageInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val report = try { StorageChecks(targetContext).run() } catch (e: Exception) { "FAIL: ${e.javaClass.simpleName}" }
        val ok = report.startsWith("CELL-07.1: PASS=8 FAIL=0")
        finish(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply { putString("stream", report) })
    }
}
