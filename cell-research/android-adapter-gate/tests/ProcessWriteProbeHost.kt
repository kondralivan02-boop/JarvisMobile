package io.jarvis.cell.adaptergate

import io.jarvis.mobile.cellresearch.*
import java.nio.file.Files
import java.nio.file.Paths
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

/** Host process/file evidence only; no AndroidKeyStore or Android runtime claim. */
object ProcessWriteProbeHost {
    @JvmStatic fun main(args: Array<String>) {
        val path = Paths.get(args[1]).resolve("history.cel")
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        fun journal() = ExperienceJournal(AtomicPrivateFileJournal(path), key, { true })
        fun event(id: Long) = VerifiedActionEvent(UUID(0, id), UUID(0, 10), id,
            System.currentTimeMillis(), RouteKind.LOCAL, ActionKind.SET_VOLUME,
            EvidenceKind.STATE_CONFIRMED, "unknown")
        if (args[0] == "child") {
            check(journal().append(event(1)))
            InterruptedWriteProbe.arm(path)
            journal().append(event(2)) // Parent SIGKILLs this child while real .tmp write is paused.
            error("Paused child unexpectedly returned")
        }
        val committed = Files.readAllBytes(path)
        check(Files.isRegularFile(path.resolveSibling("history.cel.tmp")))
        check(String(Files.readAllBytes(path.resolveSibling("history.cel.pause"))) == "flushed-before-rename")
        val first = journal().historicalSnapshot()
        check(first.size == 1 && first.single().eventId == UUID(0, 1))
        println("HOST PASS: killed writer preserved committed record; unacknowledged candidate absent")
        repeat(3) {
            val reopened = journal()
            check(reopened.historicalSnapshot() == first)
            check(!reopened.append(first.single()))
        }
        check(Files.readAllBytes(path).contentEquals(committed))
        println("HOST PASS: repeated reopen/duplicate append never changes committed bytes")
        var accesses = 0
        val offBytes = object : JournalBytes {
            override fun read(): ByteArray? { accesses++; error("OFF read") }
            override fun replace(bytes: ByteArray) { accesses++; error("OFF write") }
            override fun erase() { accesses++; error("OFF erase") }
        }
        val off = ExperienceJournal(offBytes, key, { false })
        check(off.historicalSnapshot().isEmpty() && !off.append(event(3)) && accesses == 0)
        println("HOST PASS: journal OFF after recovery performs no IO")
        println("CELL-06.5 HOST JVM: 3 PASS; Android/Keystore NOT RUN")
    }
}
