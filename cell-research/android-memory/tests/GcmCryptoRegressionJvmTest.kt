package io.jarvis.mobile.cellresearch
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

/** Research JVM test. AndroidKeyStore behavior still requires Android validation. */
object GcmCryptoRegression {
    private class MemoryStorage : JournalBytes {
        var value: ByteArray? = null
        override fun read(): ByteArray? = value?.clone()
        override fun replace(bytes: ByteArray) { value = bytes.clone() }
        override fun erase() { value = null }
    }
    @JvmStatic fun main(args: Array<String>) {
        val now = System.currentTimeMillis()
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        val wrong = SecretKeySpec(ByteArray(32) { (it+2).toByte() }, "AES")
        val item = VerifiedActionEvent(UUID.randomUUID(), UUID.randomUUID(), 1L, now,
            RouteKind.LOCAL, ActionKind.SET_FLASHLIGHT, EvidenceKind.STATE_CONFIRMED, "unknown")
        val a = MemoryStorage()
        val b = MemoryStorage()
        val first = ExperienceJournal(a, key, { true }, { now })
        val second = ExperienceJournal(b, key, { true }, { now })
        check(first.append(item))
        check(second.append(item))
        val ivStart = "CEL5-V1".length
        val ivA = requireNotNull(a.value).copyOfRange(ivStart, ivStart + 12)
        val ivB = requireNotNull(b.value).copyOfRange(ivStart, ivStart + 12)
        check(!ivA.contentEquals(ivB))
        println("PASS: distinct provider-generated GCM IVs")
        check(ExperienceJournal(b,key,{true},{now}).historicalSnapshot() == listOf(item))
        println("PASS: encrypted journal roundtrip / reopen")
        val old = requireNotNull(b.value).clone()
        b.value = old.clone().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        try { second.historicalSnapshot(); error("tamper was not rejected") }
        catch (expected: CorruptExperienceJournal) { println("PASS: tampered ciphertext rejected") }
        b.value = old
        try { ExperienceJournal(b,wrong,{true},{now}).historicalSnapshot(); error("wrong key was accepted") }
        catch (expected: CorruptExperienceJournal) { println("PASS: wrong key rejected") }
        class NoIO: JournalBytes {
            override fun read():ByteArray? = error("off path read")
            override fun replace(bytes:ByteArray): Unit = error("off path write")
            override fun erase():Unit = error("off path delete")
        }
        val disabled = ExperienceJournal(NoIO(),key)
        check(!disabled.append(item) && disabled.historicalSnapshot().isEmpty())
        println("PASS: disabled mode does no storage IO")
    }
}
