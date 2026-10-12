package io.jarvis.mobile.cellresearch

import io.jarvis.mobile.agent.Action
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

/** Standalone host tests: no Android SDK, network, model, or GitHub Actions. */
object ExperienceJournalJvmTest {
    private var tests = 0
    private fun checkCase(label: String, run: () -> Unit) {
        try { run(); tests++; println("PASS: $label") }
        catch (t: Throwable) { System.err.println("FAIL: $label: ${t.message}"); throw t }
    }
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private val wrongKey = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
    private const val NOW = 1_792_000_000_000L
    private val session = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private fun event(id: Long, at: Long = NOW, evidence: EvidenceKind = EvidenceKind.STATE_CONFIRMED,
                      sessionId: UUID = session): VerifiedActionEvent = VerifiedActionEvent(
        UUID(0,id), sessionId, 1, at, RouteKind.LOCAL, ActionKind.SET_FLASHLIGHT,
        evidence, "unknown"
    )
    private fun fixture(enabled: () -> Boolean = {true}, policy: JournalPolicy = JournalPolicy(),
                        now: () -> Long = {NOW}): Pair<ExperienceJournal, Path> {
        val path = Files.createTempDirectory("cell-05-test").resolve("events.bin")
        return ExperienceJournal(AtomicPrivateFileJournal(path), key, enabled, now, policy) to path
    }
    @JvmStatic fun main(args: Array<String>) {
        checkCase("disabled has no read or write") {
            class Tracer : JournalBytes {var count=0
                override fun read():ByteArray? {count++;return null}
                override fun replace(bytes:ByteArray) {count++}
                override fun erase() {count++}
            }
            val backend=Tracer();val journal=ExperienceJournal(backend,key)
            check(!journal.append(event(1)))
            check(journal.historicalSnapshot().isEmpty())
            check(backend.count==0)
        }
        checkCase("reopen encrypted journal across object instances") {
            val (journal,path)=fixture()
            check(journal.append(event(1)))
            check(journal.append(event(2)))
            val reopened=ExperienceJournal(AtomicPrivateFileJournal(path),key,{true},{NOW})
            check(reopened.historicalSnapshot().map{it.eventId}==listOf(event(1).eventId,event(2).eventId))
        }
        checkCase("ciphertext excludes cleartext action metadata") {
            val (journal,path)=fixture()
            check(journal.append(event(3)))
            val raw=Files.readAllBytes(path)
            check(raw.isNotEmpty())
            val blob=String(raw,Charsets.ISO_8859_1)
            check(!blob.contains("SET_FLASHLIGHT"))
            check(!blob.contains("STATE_CONFIRMED"))
        }
        checkCase("provider-generated GCM IV differs for independent writes") {
            val (first, firstPath) = fixture()
            val (second, secondPath) = fixture()
            // Same plaintext event and key, independently initialized ciphers.
            check(first.append(event(103)))
            check(second.append(event(103)))
            val prefixBytes = "CEL5-V1".toByteArray(Charsets.US_ASCII).size
            val firstBytes = Files.readAllBytes(firstPath)
            val secondBytes = Files.readAllBytes(secondPath)
            val firstIv = firstBytes.copyOfRange(prefixBytes, prefixBytes + 12)
            val secondIv = secondBytes.copyOfRange(prefixBytes, prefixBytes + 12)
            check(!firstIv.contentEquals(secondIv))
            val reopened = ExperienceJournal(AtomicPrivateFileJournal(secondPath), key, {true}, {NOW})
            check(reopened.historicalSnapshot().single().eventId == event(103).eventId)
        }
        checkCase("tampered ciphertext fails closed") {
            val (journal,path)=fixture()
            check(journal.append(event(4)))
            val data=Files.readAllBytes(path);data[data.lastIndex]=(data.last().toInt() xor 1).toByte()
            Files.write(path,data)
            var blocked=false
            try {journal.historicalSnapshot()} catch (_: CorruptExperienceJournal) {blocked=true}
            check(blocked)
            check(Files.readAllBytes(path).contentEquals(data)) // corruption never silently erased
        }
        checkCase("wrong encryption key fails authentication") {
            val (journal,path)=fixture();check(journal.append(event(5)))
            val other=ExperienceJournal(AtomicPrivateFileJournal(path),wrongKey,{true},{NOW})
            var blocked=false
            try {other.historicalSnapshot()}catch (_: CorruptExperienceJournal){blocked=true}
            check(blocked)
        }
        checkCase("idempotent event id and distinct sessions") {
            val (journal,_)=fixture()
            check(journal.append(event(6)))
            check(!journal.append(event(6)))
            check(journal.append(event(7,sessionId=UUID(0,77))))
            check(journal.historicalSnapshot().size==2)
        }
        checkCase("retains failed and unverified but never upgrades them") {
            val (journal,_)=fixture();check(journal.append(event(8,evidence=EvidenceKind.FAILED)))
            check(journal.append(event(9,evidence=EvidenceKind.RETURNED_UNVERIFIED)))
            val r=journal.historicalSnapshot()
            check(r.map{it.evidence}==listOf(EvidenceKind.FAILED,EvidenceKind.RETURNED_UNVERIFIED))
        }
        checkCase("bounded FIFO max entries") {
            val (journal,_)=fixture(policy=JournalPolicy(maxEntries=3))
            (1L..9L).forEach {check(journal.append(event(it)))}
            check(journal.historicalSnapshot().map{it.eventId}==listOf(event(7).eventId,event(8).eventId,event(9).eventId))
        }
        checkCase("stale records not returned after process restart") {
            val (journal,path)=fixture();check(journal.append(event(10)))
            val forward=ExperienceJournal(AtomicPrivateFileJournal(path),key,{true},
                {NOW+31L*24*60*60*1000})
            check(forward.historicalSnapshot().isEmpty())
            check(!Files.exists(path)) // physical TTL deletion, not just hidden on read
        }
        checkCase("oversized private journal rejected before reading") {
            val (journal,path)=fixture()
            Files.write(path, ByteArray(1_048_577))
            var rejected=false
            try { journal.historicalSnapshot() } catch (_: CorruptExperienceJournal) { rejected=true }
            check(rejected)
        }
        checkCase("remaining fresh events survive physical TTL compaction") {
            val (journal,path)=fixture()
            check(journal.append(event(70,at=NOW-29L*24*60*60*1000)))
            check(journal.append(event(71,at=NOW)))
            val moved=ExperienceJournal(AtomicPrivateFileJournal(path),key,{true},
                {NOW+2L*24*60*60*1000})
            check(moved.historicalSnapshot().size==1)
            val reopen=ExperienceJournal(AtomicPrivateFileJournal(path),key,{true},
                {NOW+2L*24*60*60*1000})
            check(reopen.historicalSnapshot().single().eventId==event(71).eventId)
        }
        checkCase("rejects stale and future appends") {
            val (journal,_)=fixture()
            check(!journal.append(event(11,at=NOW-31L*24*60*60*1000)))
            check(!journal.append(event(12,at=NOW+61_000)))
            check(journal.historicalSnapshot().isEmpty())
        }
        checkCase("explicit erasure does not touch unrelated files") {
            val (journal,path)=fixture(); val neighbor=path.parent.resolve("unrelated.txt")
            Files.write(neighbor,"untouched".toByteArray())
            check(journal.append(event(13)))
            journal.eraseByUserRequest()
            check(!Files.exists(path));check(Files.exists(neighbor))
        }
        checkCase("observer isolates storage errors") {
            val bad=object: JournalBytes {
                override fun read():ByteArray? =throw IllegalStateException("read failed")
                override fun replace(bytes:ByteArray):Unit =throw IllegalStateException("write failed")
                override fun erase()=Unit
            }
            val journal=ExperienceJournal(bad,key,{true},{NOW})
            check(!SafeExperienceObserver(journal).onVerifiedOutcome(event(14)))
        }
        checkCase("policy and record validation") {
            var rejected=0
            try {JournalPolicy(maxEntries=0)}catch (_:IllegalArgumentException){rejected++}
            try {JournalPolicy(maxAgeMs=0)}catch (_:IllegalArgumentException){rejected++}
            try {JournalPolicy(maxBytes=4)}catch (_:IllegalArgumentException){rejected++}
            try {VerifiedActionEvent(UUID(0,1),session,0,NOW,RouteKind.LOCAL,ActionKind.SET_VOLUME,EvidenceKind.BLOCKED,"unknown")}
            catch (_:IllegalArgumentException){rejected++}
            try {VerifiedActionEvent(UUID(0,1),session,1,NOW,RouteKind.LOCAL,ActionKind.SET_VOLUME,EvidenceKind.BLOCKED,"token=private")}
            catch (_:IllegalArgumentException){rejected++}
            check(rejected==5)
        }
        checkCase("typed adapter whitelists only flashlight and volume") {
            val ok=JarvisReceiptMapper.fromTypedResult(Action.SetFlashlight(true),Result.success("Flashlight on confirmed"),
                RouteKind.LOCAL,session,1,"unknown",NOW)
            check(ok?.action==ActionKind.SET_FLASHLIGHT)
            check(ok?.evidence==EvidenceKind.STATE_CONFIRMED)
            val unverified=JarvisReceiptMapper.fromTypedResult(Action.SetFlashlight(true),Result.success("accepted"),
                RouteKind.LOCAL,session,2,"unknown",NOW)
            check(unverified?.evidence==EvidenceKind.RETURNED_UNVERIFIED)
            val volume=JarvisReceiptMapper.fromTypedResult(Action.SetVolume(35),Result.success("Media volume 35% confirmed"),
                RouteKind.CLOUD,session,3,"unknown",NOW)
            check(volume?.evidence==EvidenceKind.STATE_CONFIRMED)
            val other=JarvisReceiptMapper.fromTypedResult(Action.Home,Result.success("ok"),
                RouteKind.LOCAL,session,4,"unknown",NOW)
            check(other==null)
        }
        checkCase("adapter never persists raw private action arguments") {
            val action=Action.OpenApp("SENSITIVE_APP_NAME_123")
            check(JarvisReceiptMapper.fromTypedResult(action,Result.success("ok"),
                RouteKind.LOCAL,session,5,"unknown",NOW)==null)
        }
        println("CELL-05 host Kotlin tests: $tests PASS")
    }
}
