package io.jarvis.mobile.cellresearch

import java.nio.file.Files
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

object OrphanTmpEraseJvmTest {
    @JvmStatic fun main(args: Array<String>) {
        val temp = Files.createTempDirectory("cell-temp-erase-")
        try {
            val journalFile = temp.resolve("verified_history.cel")
            val leftover = temp.resolve("verified_history.cel.tmp")
            val key = SecretKeySpec(ByteArray(32) {it.toByte()}, "AES")
            val now = System.currentTimeMillis()
            val journal = ExperienceJournal(AtomicPrivateFileJournal(journalFile), key, {true}, {now})
            val event = VerifiedActionEvent(UUID(0, 1), UUID(0, 2), 1, now,
                RouteKind.LOCAL, ActionKind.SET_VOLUME, EvidenceKind.STATE_CONFIRMED, "unknown")
            check(journal.append(event))
            // Mimic a process killed between temporary encrypted write and rename.
            Files.copy(journalFile, leftover)
            check(Files.exists(journalFile) && Files.exists(leftover))
            val neighbor = temp.resolve("unrelated.txt")
            Files.writeString(neighbor, "keep")
            journal.eraseByUserRequest()
            check(!Files.exists(journalFile)) { "MAIN_FILE_SURVIVED_ERASE" }
            check(!Files.exists(leftover)) { "ORPHAN_ENCRYPTED_TMP_SURVIVED_ERASE" }
            check(Files.readString(neighbor) == "keep")
            println("PASS: privacy erase removes active ciphertext and orphan temporary copy")
            println("PASS: unrelated private files remain untouched")
        } finally {
            Files.list(temp).use { stream -> stream.forEach { Files.deleteIfExists(it) } }
            Files.deleteIfExists(temp)
        }
    }
}
