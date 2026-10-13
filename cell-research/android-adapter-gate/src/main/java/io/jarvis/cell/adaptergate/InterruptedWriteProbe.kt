package io.jarvis.cell.adaptergate

import java.io.IOException
import java.nio.file.Path
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** TEST hook, injected only into this gate's generated copy of the pinned journal. */
object InterruptedWriteProbe {
    @Volatile private var target: Path? = null
    @Volatile private var aborted = false
    private var reached = CountDownLatch(1)
    private var resume = CountDownLatch(1)

    @Synchronized fun arm(path: Path) {
        check(target == null)
        reached = CountDownLatch(1); resume = CountDownLatch(1)
        aborted = false; target = path
    }
    fun awaitPaused(): Boolean = reached.await(8, TimeUnit.SECONDS)
    fun afterFlush(path: Path) {
        if (target != path) return
        Files.write(path.resolveSibling(path.fileName.toString() + ".pause"),
            "flushed-before-rename".toByteArray())
        reached.countDown()
        resume.await() // Deliberate paused test write; no busy loop or automatic commit.
        if (aborted) throw IOException("test write aborted")
    }
    fun abort() { aborted = true; resume.countDown() }
    @Synchronized fun reset() { check(resume.count == 0L); target = null }
}
