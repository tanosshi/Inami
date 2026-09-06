package com.tanos.inami.data

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class DesktopPlayerPoolTest {
    @Test
    fun `concurrent preloads own only one standby and release every created player`() {
        val created = AtomicInteger()
        val released = ConcurrentHashMap.newKeySet<Int>()
        val firstStandbyStarted = CountDownLatch(1)
        val finishCreation = CountDownLatch(1)
        val duplicateCreated = CountDownLatch(1)
        val pool = DesktopPlayerPool(
            createPlayer = {
                val id = created.incrementAndGet()
                if (id == 2) {
                    firstStandbyStarted.countDown()
                    check(finishCreation.await(5, TimeUnit.SECONDS))
                } else if (id > 2) {
                    duplicateCreated.countDown()
                }
                id
            },
            releasePlayer = { check(released.add(it)) },
        )
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<Int?> { pool.getOrCreateStandby() }
            assertTrue(firstStandbyStarted.await(5, TimeUnit.SECONDS))
            val secondStarted = CountDownLatch(1)
            val second = executor.submit<Int?> {
                secondStarted.countDown()
                pool.getOrCreateStandby()
            }
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS))
            val duplicate = duplicateCreated.await(250, TimeUnit.MILLISECONDS)
            finishCreation.countDown()
            assertEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS))
            assertFalse("Concurrent preparation created an unowned native player", duplicate)
        } finally {
            finishCreation.countDown()
            executor.shutdown()
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))
            pool.close()
        }
        assertEquals((1..created.get()).toSet(), released)
    }

    @Test
    fun `repeated swaps and standby retirement leave no retained players`() {
        val live = mutableSetOf<Int>()
        var created = 0
        var factoryReleases = 0
        val pool = DesktopPlayerPool(
            createPlayer = { (++created).also { check(live.add(it)) } },
            releasePlayer = { check(live.remove(it)) },
            releaseFactory = { factoryReleases++ },
        )
        repeat(1_000) {
            pool.getOrCreateStandby()
            assertEquals(2, live.size)
            pool.swapPlayers()
            pool.releaseStandby()
            assertEquals(1, live.size)
        }
        pool.close()
        pool.close()
        assertNull(pool.getOrCreateStandby())
        assertNull(pool.activePlayer)
        assertNull(pool.standbyPlayer)
        assertTrue(live.isEmpty())
        assertEquals(1, factoryReleases)
    }

    @Test
    fun `cleanup failure still releases remaining player and factory`() {
        val released = mutableListOf<Int>()
        var created = 0
        var factoryReleased = false
        val pool = DesktopPlayerPool(
            createPlayer = { ++created },
            releasePlayer = { released.add(it); if (it == 2) error("native stop failed") },
            releaseFactory = { factoryReleased = true },
        )
        pool.getOrCreateStandby()
        assertTrue(runCatching { pool.close() }.isFailure)
        assertEquals(listOf(2, 1), released)
        assertTrue(factoryReleased)
        assertNull(pool.getOrCreateStandby())
        pool.close()
    }
}
