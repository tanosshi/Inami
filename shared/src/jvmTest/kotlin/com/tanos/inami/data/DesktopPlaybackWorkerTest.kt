package com.tanos.inami.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class DesktopPlaybackWorkerTest {
    @Test fun `slow native work does not block callers and obsolete selections are coalesced`() {
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val selected = AtomicInteger(-1)
        val calls = AtomicInteger()
        val worker = DesktopPlaybackWorker()
        try {
            worker.post("slow") { entered.countDown(); check(unblock.await(5, TimeUnit.SECONDS)) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            repeat(1_000) { value -> worker.post("selection") { selected.set(value); calls.incrementAndGet() } }
            worker.post("finished") { finished.countDown() }
            assertEquals(2, worker.pendingCount)
            unblock.countDown()
            assertTrue(finished.await(5, TimeUnit.SECONDS))
            assertEquals(999, selected.get())
            assertEquals(1, calls.get())
        } finally { unblock.countDown(); worker.close() }
    }

    @Test fun `close waits for in-flight work then releases once without running pending commands`() {
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val calls = AtomicInteger()
        val worker = DesktopPlaybackWorker()
        worker.post("slow") { entered.countDown(); check(unblock.await(5, TimeUnit.SECONDS)) }
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        worker.post("obsolete") { calls.incrementAndGet() }
        worker.close { calls.addAndGet(10); closed.countDown() }
        worker.close { calls.addAndGet(100) }
        worker.post("after-close") { calls.incrementAndGet() }
        assertEquals(1L, closed.count)
        unblock.countDown()
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertEquals(10, calls.get())
    }
}
