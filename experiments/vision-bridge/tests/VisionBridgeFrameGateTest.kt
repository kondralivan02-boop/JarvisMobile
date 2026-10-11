package io.jarvis.mobile.visionbridge

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

fun main() {
    var clock = 1_000L
    val gate = VisionBridgeFrameGate(monotonicMs = { clock }, maxFrameBytes = 12)
    val peer = "a".repeat(64)
    val otherPeer = "b".repeat(64)
    val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 0xFF.toByte(), 0xD9.toByte())
    var checks = 0
    fun verify(name: String, result: Boolean) {
        check(result) { "FAIL: $name" }
        checks++
    }

    verify("starts idle", gate.snapshot() == VisionBridgeFrameGate.State.IDLE)
    verify("bad peer fingerprint rejected", gate.beginPending("not a fingerprint") == null)
    val first = requireNotNull(gate.beginPending(peer))
    verify("starts pending and not sharing", gate.snapshot() == VisionBridgeFrameGate.State.PENDING)
    verify("cannot silently replace a pending pairing", gate.beginPending(otherPeer) == null)
    verify("other peer refused", !gate.approve(first, otherPeer, "window:clash"))
    verify("blank source refused", !gate.approve(first, peer, ""))
    verify("zero ttl refused", !gate.approve(first, peer, "window:clash", 0L))
    verify("oversized ttl refused", !gate.approve(first, peer, "window:clash", 3_600_001L))
    verify("no frame before local approval", gate.acceptFrame(first, peer, "window:clash", 1L, jpeg) == null)
    verify("explicit approval required", gate.approve(first, peer, "window:clash", 10_000L))
    verify("sharing active", gate.snapshot() == VisionBridgeFrameGate.State.SHARING)
    verify("cannot pair again during sharing", gate.beginPending(peer) == null)
    verify("wrong peer refused", gate.acceptFrame(first, otherPeer, "window:clash", 1L, jpeg) == null)
    verify("different window refused", gate.acceptFrame(first, peer, "window:passwords", 1L, jpeg) == null)
    verify("negative sequence refused", gate.acceptFrame(first, peer, "window:clash", -1L, jpeg) == null)
    verify("empty frame refused", gate.acceptFrame(first, peer, "window:clash", 1L, byteArrayOf()) == null)
    verify("non jpeg refused", gate.acceptFrame(first, peer, "window:clash", 1L, byteArrayOf(1, 2, 3, 4)) == null)
    verify("oversized frame refused", gate.acceptFrame(first, peer, "window:clash", 1L, ByteArray(13) { 1 }) == null)
    val firstFrame = requireNotNull(gate.acceptFrame(first, peer, "window:clash", 1L, jpeg))
    verify("accepted frame copied", firstFrame !== jpeg && firstFrame.contentEquals(jpeg))
    firstFrame[2] = 42
    verify("caller cannot mutate original frame", jpeg[2] == 1.toByte())
    verify("sequence replay refused", gate.acceptFrame(first, peer, "window:clash", 1L, jpeg) == null)
    verify("frame rate limited", gate.acceptFrame(first, peer, "window:clash", 2L, jpeg) == null)
    clock += 1_999L
    verify("before 2 seconds rejected", gate.acceptFrame(first, peer, "window:clash", 2L, jpeg) == null)
    clock += 1L
    verify("next frame after 2 seconds accepted", gate.acceptFrame(first, peer, "window:clash", 2L, jpeg) != null)

    gate.stop()
    verify("stop makes terminal state", gate.snapshot() == VisionBridgeFrameGate.State.STOPPED)
    verify("old frame refused after stop", gate.acceptFrame(first, peer, "window:clash", 3L, jpeg) == null)
    verify("stale approval refused", !gate.approve(first, peer, "window:clash"))

    val second = requireNotNull(gate.beginPending(peer))
    verify("new grant differs from stopped grant", second != first)
    verify("prior grant cannot approve", !gate.approve(first, peer, "window:clash"))
    verify("new grant valid", gate.approve(second, peer, "window:clash", 3_000L))
    verify("old grant cannot retrieve new frame", gate.acceptFrame(first, peer, "window:clash", 1L, jpeg) == null)
    clock += 3_000L
    verify("expired session frame refused", gate.acceptFrame(second, peer, "window:clash", 1L, jpeg) == null)
    verify("expired session revoked", gate.snapshot() == VisionBridgeFrameGate.State.STOPPED)

    val third = requireNotNull(gate.beginPending(peer))
    clock += 120_000L
    verify("pending approval expires", !gate.approve(third, peer, "window:clash"))
    verify("pending expiry revokes", gate.snapshot() == VisionBridgeFrameGate.State.STOPPED)

    clock += 1L
    val fourth = requireNotNull(gate.beginPending(peer))
    verify("concurrent test grant approved", gate.approve(fourth, peer, "window:clash"))
    val ready = CountDownLatch(12)
    val start = CountDownLatch(1)
    val accepted = AtomicInteger(0)
    val workers = (0 until 12).map {
        Thread {
            ready.countDown()
            start.await()
            if (gate.acceptFrame(fourth, peer, "window:clash", 1L, jpeg) != null) {
                accepted.incrementAndGet()
            }
        }.apply { start() }
    }
    ready.await()
    start.countDown()
    workers.forEach(Thread::join)
    verify("concurrent duplicate frame accepted only once", accepted.get() == 1)
    gate.stop()

    println("VisionBridgeFrameGate: $checks/$checks PASS")
}
