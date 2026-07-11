package com.tanos.inami.data.impl

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadConcurrencyTest {
    @Test
    fun `default concurrency rotates across four lanes`() {
        assertEquals(listOf(0, 1, 2, 3, 0, 1), (0..5).map { downloadQueueLane(it, 4) })
    }

    @Test
    fun `concurrency is clamped to supported range`() {
        assertEquals(0, downloadQueueLane(7, 0))
        assertEquals(15, downloadQueueLane(31, 99))
    }
}
