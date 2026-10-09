package com.tanos.inami.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamStandInsTest {
    private val wanted = track("yt", title = "Passion", artist = "PinkPantheress", durationMs = 150_000)

    @Test
    fun `accepts the same recording under a different upload style`() {
        val ranked = rankStandIns(
            wanted,
            listOf(
                track("sc-fan", title = "PinkPantheress - Passion (Official Audio)", artist = "fanpage", durationMs = 151_000),
                track("sc-artist", title = "Passion", artist = "PinkPantheress", durationMs = 150_500),
            ),
        )

        assertEquals(listOf("sc-artist", "sc-fan"), ranked.map { it.sourceId })
    }

    @Test
    fun `rejects other versions, other songs and other lengths`() {
        val ranked = rankStandIns(
            wanted,
            listOf(
                track("remix", title = "Passion (Remix)", artist = "PinkPantheress", durationMs = 150_000),
                track("sped", title = "Passion sped up", artist = "PinkPantheress", durationMs = 150_000),
                track("other-artist", title = "Passion", artist = "Someone Else", durationMs = 150_000),
                track("other-song", title = "Boy's a liar", artist = "PinkPantheress", durationMs = 150_000),
                track("too-long", title = "Passion", artist = "PinkPantheress", durationMs = 240_000),
            ),
        )

        assertTrue(ranked.isEmpty())
    }

    @Test
    fun `keeps a version the wanted title asks for`() {
        val live = track("yt", title = "Passion (Live)", artist = "PinkPantheress", durationMs = 180_000)
        val ranked = rankStandIns(
            live,
            listOf(track("sc", title = "Passion - Live", artist = "PinkPantheress", durationMs = 181_000)),
        )

        assertEquals(listOf("sc"), ranked.map { it.sourceId })
    }

    @Test
    fun `needs an artist or a length to tell same titled songs apart`() {
        val anonymous = track("yt", title = "Passion", artist = "Unknown", durationMs = 0)

        assertTrue(rankStandIns(anonymous, listOf(track("sc", title = "Passion", artist = "x"))).isEmpty())
    }

    @Test
    fun `query uses the lead artist and the title`() {
        assertEquals(
            "PinkPantheress Passion",
            standInQuery(track("yt", title = "Passion", artist = "PinkPantheress & Ice Spice")),
        )
        assertNull(standInQuery(track("yt", title = " ", artist = "PinkPantheress")))
    }

    @Test
    fun `earlier stage wins even when a later one finishes first`() = runTest {
        val result = firstByPriority(
            listOf(
                suspend { delay(1_000); "invidious" },
                suspend { "soundcloud" },
            ),
        )

        assertEquals("invidious", result)
    }

    @Test
    fun `failed and timed out stages fall through to the next`() = runTest {
        val failures = mutableListOf<Int>()
        val result = firstByPriority(
            listOf(
                suspend { error("instance down") },
                suspend { withTimeout(10) { delay(1_000); "late" } },
                suspend { null },
                suspend { "soundcloud" },
            ),
        ) { index, _ -> failures += index }

        assertEquals("soundcloud", result)
        assertEquals(listOf(0, 1), failures.sorted())
    }

    private fun track(
        id: String,
        title: String,
        artist: String?,
        durationMs: Long = 0,
    ) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://example.com/$id",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = StreamSource.SOUNDCLOUD,
    )
}
