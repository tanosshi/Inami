package com.tanos.inami.common

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OnlineTrackCleanupTest {

    @Test
    fun `video and topic copies of one song fold while live takes and other acts stay`() {
        val tracks = listOf(
            track("video", "Hello (Official Video)", "Adele"),
            track("topic", "Hello", "Adele"),
            track("live", "Hello (Live at the BBC)", "Adele"),
            track("namesake", "Hello", "Lionel Richie"),
            track("video", "Hello", "Adele"),
        )

        assertEquals(listOf("video", "live", "namesake"), collapseTrackVersions(tracks).map { it.sourceId })
    }

    @Test
    fun `soulseek files never fold`() {
        val tracks = listOf(
            track("a", "Hello", "Adele", StreamSource.SOULSEEK),
            track("b", "Hello", "Adele", StreamSource.SOULSEEK),
        )

        assertEquals(2, collapseTrackVersions(tracks).size)
    }

    @Test
    fun `song version key ignores decorations and punctuation but not version tags`() {
        assertEquals(songVersionKey("Hello (Official Video)", "Adele"), songVersionKey("Hello!", "ADELE"))
        assertNotEquals(songVersionKey("Hello", "Adele"), songVersionKey("Hello (Slowed)", "Adele"))
        assertNotEquals(songVersionKey("Hello", "Adele"), songVersionKey("Hello", "Lionel Richie"))
    }

    @Test
    fun `best recording skips previews and other versions`() {
        val tracks = listOf(
            track("slowed", "Hello (Slowed + Reverb)", "Adele", durationMs = 330_000L),
            track("preview", "Hello", "Adele", durationMs = 30_000L),
            track("real", "Hello", "Adele", durationMs = 295_000L),
        )

        assertEquals("real", tracks.bestRecordingFor("Hello", "Adele")?.sourceId)
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        backend: StreamSource = StreamSource.NEWPIPE,
        durationMs: Long = 295_000L,
    ) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://example.com/$id",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = backend,
    )
}
