package com.tanos.inami.provider.soulseek.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShareSnapshotTest {
    private val snapshot = ShareSnapshot(
        listOf(
            ShareEntry("Music\\Artist A\\Album\\01 Song One.flac", "content://a", 30_000_000),
            ShareEntry("Music\\Artist A\\Album\\02 Song Two.flac", "content://b", 31_000_000),
            ShareEntry("Music\\Artist B\\Live\\01 Song One.mp3", "content://c", 8_000_000),
        ),
        builtAt = 0L,
    )

    @Test
    fun `search matches every word and honours exclusions`() {
        assertEquals(2, snapshot.search("song one", 10).size)
        assertEquals(1, snapshot.search("song one -mp3", 10).size)
        assertEquals(0, snapshot.search("missing", 10).size)
    }

    @Test
    fun `finds files by path regardless of case or separator`() {
        assertNotNull(snapshot.find("music/artist a/album/02 song two.flac"))
        assertNull(snapshot.find("Music\\Nope.flac"))
    }

    @Test
    fun `groups files into folders for browsing`() {
        assertEquals(2, snapshot.folders.size)
        assertEquals(2, snapshot.folder("Music\\Artist A").sumOf { it.files.size })
    }
}
