package com.tanos.inami.data.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadWorkerProgressTest {
    @Test
    fun `known transfer derives received bytes and speed`() {
        val transfer = parseYtDlpTransfer(
            line = "[download] 25.0% of 40.0MiB at 2.0MiB/s ETA 00:15",
            progress = 0.25f,
        )

        assertEquals(10L * 1_048_576L, transfer.bytesReceived)
        assertEquals(40L * 1_048_576L, transfer.totalBytes)
        assertEquals(2L * 1_048_576L, transfer.bytesPerSecond)
    }

    @Test
    fun `unknown transfer keeps total absent while reporting bytes`() {
        val transfer = parseYtDlpTransfer(
            line = "[download] 12.5MiB at 512.0KiB/s ETA Unknown",
            progress = 0f,
        )

        assertEquals(TWELVE_POINT_FIVE_MIB, transfer.bytesReceived)
        assertNull(transfer.totalBytes)
        assertEquals(512L * 1_024L, transfer.bytesPerSecond)
    }

    private companion object {
        const val TWELVE_POINT_FIVE_MIB = 13_107_200L
    }
}
