package io.jarvis.cell07.storagegate

import java.nio.file.*
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

fun main(args: Array<String>) {
    val directory = Paths.get(args[0]).resolve(args[2])
    val keys = object : RecoveryKeys {
        private val file = directory.resolve("HOST_TEST_KEY")
        override fun exists(): Boolean = Files.exists(file)
        override fun getOrCreate(allowCreate: Boolean): javax.crypto.SecretKey {
            if (!exists()) {
                check(allowCreate)
                Files.createDirectories(directory)
                // Deliberately synthetic host-test key, never Android signing/owner material.
                Files.write(file, ByteArray(32) { (it + 1).toByte() })
            }
            return SecretKeySpec(Files.readAllBytes(file), "AES")
        }
        override fun remove() { Files.deleteIfExists(file) }
    }
    val suite = ProcessRecoveryChecks(directory, keys, UUID.randomUUID().toString(), if (args[2] == "timeout") 100L else 180_000L)
    when (args[1]) {
        "prepare" -> {
            println(suite.prepare(RecoveryMode.valueOf(args[2])))
            Files.write(directory.resolve("ready"), byteArrayOf(1))
            Thread.sleep(60_000) // Parent must SIGKILL; bounded safety timeout.
            error("Parent did not terminate test process")
        }
        "verify" -> println(suite.verify(RecoveryMode.valueOf(args[2])))
        "cleanup" -> suite.cleanup()
        "negative" -> {
            when (args[2]) {
                "same_process" -> {
                    suite.prepare(RecoveryMode.READ)
                    check(runCatching { suite.verify(RecoveryMode.READ) }.isFailure)
                }
                "prepare_collision" -> {
                    suite.prepare(RecoveryMode.READ)
                    check(runCatching { suite.prepare(RecoveryMode.READ) }.isFailure)
                }
                "no_checkpoint" -> check(runCatching { suite.verify(RecoveryMode.READ) }.isFailure)
                "timeout" -> {
                    suite.prepare(RecoveryMode.INTERRUPTED)
                    val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
                    while (suite.inspect() != CheckpointState.EXPIRED) {
                        check(System.nanoTime() < deadline); Thread.sleep(10)
                    }
                    check(Files.isRegularFile(directory.resolve("records.cel")))
                    check(!Files.exists(directory.resolve("records.cel.tmp")))
                    check(runCatching { suite.verify(RecoveryMode.INTERRUPTED) }.isFailure)
                }
                else -> error("Unknown case")
            }
            suite.cleanup(); println("HOST NEGATIVE PASS")
        }
        else -> error("Unknown phase")
    }
}
