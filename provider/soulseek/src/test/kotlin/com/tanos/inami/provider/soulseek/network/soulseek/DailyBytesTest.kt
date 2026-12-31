package com.tanos.inami.provider.soulseek.network.soulseek

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyBytesTest {
    @Test
    fun `the limit starts again after a day`() {
        var now = 0L
        val bytes = DailyBytes { now }
        bytes.add("Peer", 100)
        now = TimeUnit.HOURS.toMillis(20)
        bytes.add("peer", 50)
        assertEquals(150L, bytes.of("PEER"))

        now = TimeUnit.HOURS.toMillis(24)
        assertEquals(0L, bytes.of("peer"))
    }
}
