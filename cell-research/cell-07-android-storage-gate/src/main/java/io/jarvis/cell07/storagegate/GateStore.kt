package io.jarvis.cell07.storagegate

import io.jarvis.mobile.cell07.*
import io.jarvis.mobile.cellresearch.AtomicPrivateFileJournal
import java.io.*
import java.nio.file.Path
import javax.crypto.SecretKey

/** TEST ONLY. One serialized owner, default OFF; never a Jarvis authorization source. */
class GateStore(path: Path, private val keyFactory: () -> SecretKey) : MemoryProvider {
    val lifecycle = MemoryContextGenerationGuard()
    private val disk = AtomicPrivateFileJournal(path)
    private var cipher: Cell07Cipher? = null
    private fun codec() = cipher ?: Cell07Cipher(keyFactory()).also { cipher = it }
    private fun load(): List<MemoryRecord> {
        val blob = disk.read() ?: return emptyList()
        return DataInputStream(ByteArrayInputStream(codec().decrypt(blob))).use { input ->
            check(input.readInt() == 1)
            val count = input.readInt(); check(count in 0..128)
            val records = List(count) {
                MemoryRecord(input.readUTF(), MemoryType.valueOf(input.readUTF()), input.readUTF(),
                    MemoryStatus.valueOf(input.readUTF()), input.readLong(), MemoryScope.valueOf(input.readUTF()))
            }
            check(input.available() == 0); check(records.map { it.id }.distinct().size == count)
            records
        }
    }
    private fun save(records: List<MemoryRecord>) {
        check(records.size <= 128)
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { out ->
            out.writeInt(1); out.writeInt(records.size)
            records.forEach { r ->
                out.writeUTF(r.id); out.writeUTF(r.type.name); out.writeUTF(r.content)
                out.writeUTF(r.status.name); out.writeLong(r.version); out.writeUTF(r.scope.name)
            }
        }
        disk.replace(codec().encrypt(output.toByteArray()))
    }
    @Synchronized fun enable() { lifecycle.enable() }
    @Synchronized fun disable() { lifecycle.disable() }
    @Synchronized fun candidate(id: String, content: String, version: Long = 1) {
        check(lifecycle.isContextAvailable()); require(version > 0 && content.length <= 1024)
        val old = load(); check(old.none { it.id == id })
        save(old + MemoryRecord(id, MemoryType.PREFERENCE, content, MemoryStatus.CANDIDATE, version))
    }
    @Synchronized fun confirm(id: String, version: Long) {
        check(lifecycle.isContextAvailable())
        val old = load(); val target = old.single { it.id == id }
        check(target.status == MemoryStatus.CANDIDATE && target.version == version)
        save(old.map { if (it.id == id) it.copy(status = MemoryStatus.CONFIRMED) else it })
    }
    @Synchronized fun delete(id: String) {
        check(lifecycle.isContextAvailable())
        lifecycle.beginDelete()
        // Failed deletion deliberately leaves DELETING; enable must fail closed.
        save(load().filterNot { it.id == id }); lifecycle.finishDeletion()
    }
    @Synchronized fun wipe() {
        lifecycle.beginWipe(); disk.erase(); lifecycle.finishDeletion()
    }
    override suspend fun query(request: MemoryQuery): MemoryResult = queryLocked(request)
    @Synchronized private fun queryLocked(request: MemoryQuery): MemoryResult {
        if (!lifecycle.isContextAvailable()) return MemoryResult.Off
        require(request.limit in 1..128)
        return try {
            // The context limit counts only eligible records, never earlier candidates.
            val records = load().filter { it.status == MemoryStatus.CONFIRMED &&
                (request.scope == null || it.scope.name == request.scope) }
            if (records.isEmpty()) MemoryResult.Empty else MemoryResult.Available(records.take(request.limit))
        } catch (_: Exception) { MemoryResult.Unavailable }
    }
}
