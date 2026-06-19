package com.tanos.inami.data.impl

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class StrictYouTubeSearchTest {
    @Test
    fun `first three youtube results are always preserved and later results require every token`() {
        val tracks = listOf(
            track("unrelated one"),
            track("unrelated two"),
            track("unrelated three"),
            track("Mix 2024", "Nightcore"),
            track("Nightcore mix", "Someone"),
            track("2024 compilation", "Someone"),
        )

        val filtered = applyStrictYouTubeSearch("nightcore 2024", tracks, enabled = true)

        assertEquals(listOf(tracks[0], tracks[1], tracks[2], tracks[3]), filtered)
    }

    @Test
    fun `query token order does not matter`() {
        val tracks = List(3) { track("free result $it") } + track("2024 nightcore mix")

        assertEquals(4, applyStrictYouTubeSearch("nightcore 2024", tracks, true).size)
    }

    @Test
    fun `disabled strict mode returns all results unchanged`() {
        val tracks = List(6) { track("result $it") }
        assertEquals(tracks, applyStrictYouTubeSearch("missing words", tracks, enabled = false))
    }

    private fun track(title: String, artist: String? = null) = RemoteTrack(
        sourceId = title,
        sourceUrl = "https://youtube.test/$title",
        title = title,
        artist = artist,
        backend = StreamSource.NEWPIPE,
    )
}
