package io.jarvis.cell07.storagegate

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle

/** Registered runner for both 07.1 suite and separate 07.2 process phases. */
class StorageInstrumentation : Instrumentation() {
    private var phase: String? = null
    private var mode: String? = null
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        phase = arguments?.getString("phase")
        mode = arguments?.getString("mode")
        start()
    }
    override fun onStart() {
        var ok = false
        val report = try {
            if (phase == null) {
                StorageChecks(targetContext).run().also { ok = it.startsWith("CELL-07.1: PASS=8 FAIL=0") }
            } else {
                AndroidRecoveryGate(targetContext).phase(requireNotNull(phase), RecoveryMode.valueOf(requireNotNull(mode)))
                    .also { ok = true }
            }
        } catch (error: Exception) {
            "CELL072_FAILED [${phase ?: "suite"}/${mode ?: "none"}] ${error.javaClass.simpleName}"
        }
        finish(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("stream", report)
            putString("cell_status", if (!ok) "FAIL" else if (phase == null || phase == "verify") "PASS" else "NOT RUN")
        })
    }
}
