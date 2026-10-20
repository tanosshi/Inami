package com.tanos.inami.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnotherCopyPickerTest {

    private val original = track("dead", "Decaying Silo (V2)", "advelux", 180_000)

    @Test
    fun `picks the same song from another upload and skips the failed one`() {
        val picked = pickAnotherCopy(
            original,
            listOf(
                track("dead", "Decaying Silo (V2)", "advelux", 180_000),
                track("other", "Decaying Silo (V2) - Flood Escape 2 OST", "Crazyblox Games", 181_500),
                track("same-artist", "Decaying Silo V2", "advelux", 183_000),
            ),
            excludedIds = setOf("dead"),
        )
        assertEquals("same-artist", picked?.sourceId)
    }

    @Test
    fun `rejects other songs, other lengths and soulseek results`() {
        val picked = pickAnotherCopy(
            original,
            listOf(
                track("wrong-song", "Active Volcanic Mines (V4)", "advelux", 180_000),
                track("too-long", "Decaying Silo (V2) Extended", "advelux", 400_000),
                track("p2p", "Decaying Silo (V2)", "advelux", 180_000, StreamSource.SOULSEEK),
            ),
            excludedIds = setOf("dead"),
        )
        assertNull(picked)
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        durationMs: Long,
        backend: StreamSource = StreamSource.YT_DLP,
    ) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://music.youtube.com/watch?v=$id",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = backend,
    )
}
