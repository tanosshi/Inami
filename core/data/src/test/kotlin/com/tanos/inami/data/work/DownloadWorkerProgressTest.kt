package com.tanos.inami.data.work

import org.junit.Assert.assertTrue
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.MetadataEnricherOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.tanos.inami.model.DownloadFormat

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

    @Test
    fun `the sign-in check is named and never shown as raw output`() {
        val output = "WARNING: [youtube] No title found\nERROR: [youtube] abc: Sign in to confirm you’re not a bot. See https://example.com"
        val kind = failureKind(output)
        assertEquals(DownloadFailureKind.SIGN_IN_CHECK, kind)
        assertTrue("ERROR" !in shownFailure(output, kind))
        assertEquals(DownloadFailureKind.NETWORK, failureKind("ERROR: HTTP Error 503"))
        assertTrue("ERROR" !in shownFailure("ERROR: HTTP Error 503", DownloadFailureKind.NETWORK))
        assertEquals("Not enough space", shownFailure("Not enough space", DownloadFailureKind.STORAGE_FULL))
    }

    @Test
    fun `a download only waits for metadata its file can hold`() {
        val kept = MetadataEnricherOption.entries.forFileTags()
        assertTrue(kept.containsAll(listOf(MetadataEnricherOption.LYRICS_LRCLIB, MetadataEnricherOption.TAGS_ITUNES)))
        assertTrue(kept.none { it.name.startsWith("COMMENTS_") || it.name.startsWith("ARTIST_IMAGES_") })
    }

    @Test
    fun `the name of the finished file is known before it loads`() {
        assertEquals("My Song v1.5.mp3", announcedFileName("[name] /data/cache/1/My Song v1.5.webm", DownloadFormat.MP3))
        assertNull(announcedFileName("[download]  12.0% of 4.00MiB", DownloadFormat.FLAC))
    }

    private companion object {
        const val TWELVE_POINT_FIVE_MIB = 13_107_200L
    }
}
