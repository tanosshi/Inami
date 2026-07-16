package com.tanos.inami.feature.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadActionStateTest {

    @Test
    fun `opening downloads hides current jobs through progress updates`() {
        val active = setOf("first")
        val seen = markDownloadsSeen(emptyList(), active)

        assertFalse(containsUnseenDownloads(active, seen))
        assertFalse(containsUnseenDownloads(setOf("first"), seen))
    }

    @Test
    fun `new job makes action visible again`() {
        val seen = markDownloadsSeen(emptyList(), setOf("first"))

        assertTrue(containsUnseenDownloads(setOf("first", "second"), seen))
    }

    @Test
    fun `finished jobs are pruned from saved state`() {
        val seen = markDownloadsSeen(emptyList(), setOf("first", "second"))

        assertFalse(retainActiveDownloadIds(seen, setOf("second")).contains("first"))
    }
}
