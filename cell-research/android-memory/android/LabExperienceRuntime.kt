package io.jarvis.mobile.cellresearch.android

import android.content.Context
import io.jarvis.mobile.cellresearch.BoundedExperienceWriter
import io.jarvis.mobile.cellresearch.LabEvidenceReceiptPort

/**
 * CELL-05.3 research-only Lab facade. Nothing in app/ currently references it.
 *
 * Construct once OFF the UI/microphone thread. KeyStore and private storage
 * initialization can block; never initialize inside an Android action callback.
 * If the Lab feature is off, the package differs, or key/storage is unavailable,
 * the native TaskEvidenceLedger still receives each receipt through [receipts].
 * Turning ON from an initially OFF process requires re-creation of the facade.
 */
object LabExperienceRuntime {
    private const val LAB_ID = "io.jarvis.mobile.lab"
    private const val PREFS = "cell_lab_experiment"
    private const val FLAG = "cell_history_enabled"

    class Session internal constructor(
        val receipts: LabEvidenceReceiptPort,
        val storageReady: Boolean,
        private val writer: BoundedExperienceWriter?
    ) : AutoCloseable {
        /** Never wait for persistence on an Android UI or microphone thread. */
        override fun close() { writer?.close() }
    }

    fun open(context: Context): Session {
        val app = context.applicationContext
        // Non-Lab builds cannot enable memory even with injected preferences.
        if (app.packageName != LAB_ID) return disabled()
        val prefs = try {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        } catch (_: Exception) { return disabled() }
        val initialOn = try { prefs.getBoolean(FLAG, false) } catch (_: Exception) { false }
        if (!initialOn) return disabled()

        // Factory uses AndroidKeyStore and private filesDir; never block a
        // voice callback on construction. Absence of key/provider -> disabled.
        val writer = try { LabExperienceFactory.createIfEnabled(app) }
                     catch (_: Exception) { null }
        if (writer == null) return disabled()
        val port = LabEvidenceReceiptPort(
            enabled = { prefs.getBoolean(FLAG, false) && app.packageName == LAB_ID },
            sink = { event -> writer.offer(event) }
        )
        return Session(port, true, writer)
    }

    private fun disabled(): Session = Session(LabEvidenceReceiptPort(), false, null)
}
