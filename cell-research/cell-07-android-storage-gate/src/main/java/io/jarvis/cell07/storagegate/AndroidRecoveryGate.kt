package io.jarvis.cell07.storagegate

import android.content.Context
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Stable TEST-only aliases in this independent APK UID, never Jarvis aliases. */
class AndroidRecoveryGate(private val context: Context) {
    companion object {
        private val processToken = UUID.randomUUID().toString()
        private val lock = Any()
        private val sessions = mutableMapOf<RecoveryMode, ProcessRecoveryChecks>()
    }
    fun phase(phase: String, mode: RecoveryMode): String = synchronized(lock) {
        check(context.packageName == "io.jarvis.cell07.storagegate")
        check(Looper.myLooper() != Looper.getMainLooper())
        val root = context.filesDir.toPath().resolve("cell072").resolve(mode.name)
        val alias = "cell072_gate_" + mode.name
        val keys = object : RecoveryKeys {
            private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            override fun exists(): Boolean = store().containsAlias(alias)
            override fun getOrCreate(allowCreate: Boolean): SecretKey {
                (store().getKey(alias, null) as? SecretKey)?.let { return it }
                check(allowCreate) { "Key unavailable; no regeneration" }
                return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                    init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true).build())
                }.generateKey().also { check(it.encoded == null) }
            }
            override fun remove() { store().deleteEntry(alias) }
        }
        val checks = sessions.getOrPut(mode) { ProcessRecoveryChecks(root, keys, processToken) }
        when (phase) {
            "inspect" -> checks.inspect().name
            "prepare" -> checks.prepare(mode)
            "verify" -> checks.verify(mode)
            "cleanup" -> { checks.cleanup(); sessions.remove(mode); "CELL072_CLEANED ${mode.name}" }
            else -> error("Unknown phase")
        }
    }
}
