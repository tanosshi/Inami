package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.ResolveLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaylistUiKeysTest {

    @Test
    fun `resolve log key is stable and distinguishes changed rows`() {
        val row = ResolveLogEntry(100, "Resolved song", isError = false)

        assertEquals(resolveLogStableKey(row), resolveLogStableKey(row.copy()))
        assertNotEquals(resolveLogStableKey(row), resolveLogStableKey(row.copy(timestampMillis = 101)))
        assertNotEquals(resolveLogStableKey(row), resolveLogStableKey(row.copy(isError = true)))
    }
}
