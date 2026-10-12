package io.jarvis.mobile.cellresearch.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.jarvis.mobile.cellresearch.AtomicPrivateFileJournal
import io.jarvis.mobile.cellresearch.BoundedExperienceWriter
import io.jarvis.mobile.cellresearch.ExperienceJournal
import io.jarvis.mobile.cellresearch.SafeExperienceObserver
import java.nio.file.Path
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Unwired Android-only adapter. Must be compiled inside a future authorized
 * Lab-only Android source set; no permissions, UI, owner or voice hooks here.
 * Fail-closed for storage availability and fail-open for existing Jarvis actions.
 */
object LabExperienceFactory {
    private const val LAB_ID = "io.jarvis.mobile.lab"
    private const val PREFS = "cell_lab_experiment"
    private const val FLAG = "cell_history_enabled"
    private const val KEY_ALIAS = "cell_lab_experience_v1"

    /** Default is OFF, so no Keystore read/write or filesystem access occurs. */
    fun createIfEnabled(context: Context): BoundedExperienceWriter? {
        if (context.packageName != LAB_ID) return null
        val app = context.applicationContext
        val settings = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun enabled() = app.packageName == LAB_ID && settings.getBoolean(FLAG, false)
        if (!enabled()) return null
        return runCatching {
            val key = loadOrCreateKey()
            val path: Path = app.filesDir.toPath().resolve("cell_research/verified_history.cel")
            val journal = ExperienceJournal(
                AtomicPrivateFileJournal(path), key, enabled = ::enabled
            )
            BoundedExperienceWriter(SafeExperienceObserver(journal), enabled = ::enabled)
        }.getOrNull()
    }

    private fun loadOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
