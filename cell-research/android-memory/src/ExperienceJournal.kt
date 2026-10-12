package io.jarvis.mobile.cellresearch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * CELL-05: research-only, write-only-from-app perspective historical event journal.
 * No action arguments, user speech, screenshots, contact data, LLM replies or credentials.
 * This is not in the Android app source set. Caller must supply app-private storage
 * and an Android Keystore-backed AES key before production integration.
 */
enum class ActionKind { SET_FLASHLIGHT, SET_VOLUME }
enum class EvidenceKind { STATE_CONFIRMED, RETURNED_UNVERIFIED, FAILED, BLOCKED, CANCELLED }
enum class RouteKind { LOCAL, CLOUD }

data class VerifiedActionEvent(
    val eventId: UUID,
    val sessionId: UUID,
    val taskId: Long,
    val createdAtMs: Long,
    val route: RouteKind,
    val action: ActionKind,
    val evidence: EvidenceKind,
    val buildRef: String
) {
    init {
        require(taskId > 0L && createdAtMs > 0L)
        require(buildRef == "unknown" || Regex("[0-9a-f]{40}").matches(buildRef))
    }
}

data class JournalPolicy(
    val maxEntries: Int = 128,
    val maxAgeMs: Long = 30L * 24 * 60 * 60 * 1000,
    val maxBytes: Int = 65_536
) {
    init {
        require(maxEntries in 1..512)
        require(maxAgeMs in 1..(365L * 24 * 60 * 60 * 1000))
        require(maxBytes in 1024..1_048_576)
    }
}

interface JournalBytes {
    fun read(): ByteArray?
    /** Must replace the entire blob atomically or throw without corrupting old state. */
    fun replace(bytes: ByteArray)
    fun erase()
}

/** Use ONLY with Context.filesDir (never cache/external storage); no cleartext file. */
class AtomicPrivateFileJournal(private val file: Path) : JournalBytes {
    override fun read(): ByteArray? {
        if (!Files.isRegularFile(file)) return null
        // Reject oversized files before allocation, including externally corrupted ones.
        if (Files.size(file) > MAX_ENCRYPTED_FILE_BYTES) throw CorruptExperienceJournal("Journal file too large")
        return Files.readAllBytes(file)
    }
    override fun replace(bytes: ByteArray) {
        val dir = requireNotNull(file.parent) { "Private directory required" }
        Files.createDirectories(dir)
        val tmp = dir.resolve(file.fileName.toString() + ".tmp")
        try {
            Files.newOutputStream(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE).use { out ->
                out.write(bytes)
                out.flush()
            }
            // Atomic rename within the same private filesystem. Do not silently
            // downgrade to non-atomic writes on unsupported filesystems.
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }
    override fun erase() {
        // A sudden process death may leave the encrypted staging snapshot.
        // An explicit privacy erase must remove that copy as well. Always
        // attempt both removals even when deleting the main file fails.
        try { Files.deleteIfExists(file) }
        finally { Files.deleteIfExists(file.resolveSibling(file.fileName.toString() + ".tmp")) }
    }

    companion object { private const val MAX_ENCRYPTED_FILE_BYTES = 1_048_576 }
}

class CorruptExperienceJournal(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Ciphertext is authenticated AES-256-GCM (versioned header), key injected from
 * trusted Android Keystore in actual Android integration, never persisted here.
 * No model-facing retrieval and no ability to dispatch actions.
 */
class ExperienceJournal(
    private val bytes: JournalBytes,
    private val key: SecretKey,
    private val enabled: () -> Boolean = { false },
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val policy: JournalPolicy = JournalPolicy()
) {
    init { require(key.algorithm.equals("AES", ignoreCase = true)) }

    // One process-wide monitor coordinates read-modify-write, TTL cleanup and
    // explicit erase across *all* ExperienceJournal instances, not just `this`.
    // This does not protect against another Android process writing the file;
    // production must keep the Lab journal single-process / single-writer.
    fun append(event: VerifiedActionEvent): Boolean = synchronized(PROCESS_JOURNAL_LOCK) {
        if (!enabled()) return@synchronized false // feature-off: absolutely no IO
        val now = nowMs()
        if (event.createdAtMs > now + MAX_CLOCK_SKEW_MS || event.createdAtMs < now - policy.maxAgeMs)
            return@synchronized false
        val old = readValidated(now)
        if (old.any { it.eventId == event.eventId }) return@synchronized false
        val current = (old + event).takeLast(policy.maxEntries)
        bytes.replace(encrypt(encode(current)))
        true
    }

    /** Diagnostic-only: immutable historical observations, never current-state truth. */
    fun historicalSnapshot(): List<VerifiedActionEvent> = synchronized(PROCESS_JOURNAL_LOCK) {
        if (!enabled()) emptyList() else readValidated(nowMs()).toList()
    }

    /** Explicit privacy action. Cannot race an in-process journal append. */
    fun eraseByUserRequest() = synchronized(PROCESS_JOURNAL_LOCK) { bytes.erase() }

    private fun readValidated(now: Long): List<VerifiedActionEvent> {
        val raw = bytes.read() ?: return emptyList()
        if (raw.size > policy.maxBytes) throw CorruptExperienceJournal("Journal exceeds quota")
        val parsed = decode(decrypt(raw))
        val retained = parsed.filter { it.createdAtMs <= now + MAX_CLOCK_SKEW_MS &&
            it.createdAtMs >= now - policy.maxAgeMs }.takeLast(policy.maxEntries)
        // Data minimization must affect disk, not merely returned diagnostics.
        if (retained.size != parsed.size) {
            if (retained.isEmpty()) bytes.erase() else bytes.replace(encrypt(encode(retained)))
        }
        return retained
    }

    private fun encode(items: List<VerifiedActionEvent>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { stream ->
            stream.writeInt(VERSION)
            stream.writeInt(items.size)
            for (v in items) {
                stream.writeLong(v.eventId.mostSignificantBits)
                stream.writeLong(v.eventId.leastSignificantBits)
                stream.writeLong(v.sessionId.mostSignificantBits)
                stream.writeLong(v.sessionId.leastSignificantBits)
                stream.writeLong(v.taskId)
                stream.writeLong(v.createdAtMs)
                stream.writeByte(v.route.ordinal)
                stream.writeByte(v.action.ordinal)
                stream.writeByte(v.evidence.ordinal)
                stream.writeUTF(v.buildRef)
            }
        }
        return out.toByteArray()
    }

    private fun decode(payload: ByteArray): List<VerifiedActionEvent> = try {
        DataInputStream(ByteArrayInputStream(payload)).use { stream ->
            if (stream.readInt() != VERSION) throw CorruptExperienceJournal("Wrong schema version")
            val count = stream.readInt()
            if (count !in 0..512) throw CorruptExperienceJournal("Invalid record count")
            val result = ArrayList<VerifiedActionEvent>(count)
            val seen = mutableSetOf<UUID>()
            repeat(count) {
                val eventId = UUID(stream.readLong(), stream.readLong())
                val sessionId = UUID(stream.readLong(), stream.readLong())
                val taskId = stream.readLong()
                val ts = stream.readLong()
                val route = RouteKind.values().getOrNull(stream.readUnsignedByte())
                    ?: throw CorruptExperienceJournal("Invalid route")
                val action = ActionKind.values().getOrNull(stream.readUnsignedByte())
                    ?: throw CorruptExperienceJournal("Invalid action")
                val evidence = EvidenceKind.values().getOrNull(stream.readUnsignedByte())
                    ?: throw CorruptExperienceJournal("Invalid evidence")
                val build = stream.readUTF()
                if (!seen.add(eventId)) throw CorruptExperienceJournal("Duplicate event ID")
                result.add(VerifiedActionEvent(eventId, sessionId, taskId, ts, route, action, evidence, build))
            }
            if (stream.available() != 0) throw CorruptExperienceJournal("Trailing bytes")
            result
        }
    } catch (e: CorruptExperienceJournal) {
        throw e
    } catch (e: Exception) {
        throw CorruptExperienceJournal("Malformed journal", e)
    }

    private fun encrypt(clear: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // AndroidKeyStore keys with randomizedEncryptionRequired=true reject a
        // caller-supplied IV, even a SecureRandom-generated one. Let the
        // provider generate the nonce, then persist its actual IV for decrypt.
        // Never relax the Android Keystore randomized-encryption requirement.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv ?: throw CorruptExperienceJournal("GCM provider supplied no IV")
        if (iv.size != IV_BYTES) throw CorruptExperienceJournal("Unexpected GCM IV size")
        cipher.updateAAD(HEADER)
        val blob = HEADER + iv + cipher.doFinal(clear)
        if (blob.size > policy.maxBytes) throw CorruptExperienceJournal("Encrypted journal exceeds quota")
        return blob
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        if (blob.size <= HEADER.size + IV_BYTES + 16 || !blob.copyOfRange(0, HEADER.size).contentEquals(HEADER))
            throw CorruptExperienceJournal("Unknown journal header")
        val iv = blob.copyOfRange(HEADER.size, HEADER.size + IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        return try {
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(HEADER)
            cipher.doFinal(blob.copyOfRange(HEADER.size + IV_BYTES, blob.size))
        } catch (e: Exception) {
            throw CorruptExperienceJournal("Journal authentication failed", e)
        }
    }

    companion object {
        private val PROCESS_JOURNAL_LOCK = Any()
        private const val VERSION = 1
        private const val IV_BYTES = 12
        private const val MAX_CLOCK_SKEW_MS = 60_000L
        private val HEADER = "CEL5-V1".toByteArray(Charsets.US_ASCII)
    }
}

/** Exception isolation: memory failure must not alter the Android result or block dispatch. */
class SafeExperienceObserver(private val journal: ExperienceJournal) {
    fun onVerifiedOutcome(event: VerifiedActionEvent): Boolean = try {
        journal.append(event)
    } catch (_: Exception) { false }

    /** Privacy erase is explicit, not tied to the feature-enabled flag. */
    fun eraseByUserRequest(): Boolean = try {
        journal.eraseByUserRequest()
        true
    } catch (_: Exception) { false }
}
