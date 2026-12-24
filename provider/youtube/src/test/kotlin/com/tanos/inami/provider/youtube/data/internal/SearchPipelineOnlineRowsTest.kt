package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.OnlineRowPurpose
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchPipelineOnlineRowsTest {

    private val related = listOf(
        track("video", "Hello (Official Video)", "Adele"),
        track("talk", "How to be confident in every conversation you have", "TEDx Talks", seconds = 900),
        track("topic", "Hello", "Adele"),
        track("live", "Hello (Live at the BBC)", "Adele"),
    )

    @Test
    fun `discovery drops talks and folds copies of one song in order`() {
        val cleaned = SearchPipeline.cleanOnlineRows(related, OnlineRowPurpose.DISCOVERY)

        assertEquals(listOf("video", "live"), cleaned.map { it.sourceId })
    }

    @Test
    fun `collection keeps every row`() {
        val cleaned = SearchPipeline.cleanOnlineRows(related, OnlineRowPurpose.COLLECTION)

        assertEquals(related.map { it.sourceId }, cleaned.map { it.sourceId })
    }

    @Test
    fun `discovery takes uploader dash titles apart`() {
        val cleaned = SearchPipeline.cleanOnlineRows(
            listOf(track("upload", "Adele - Rolling in the Deep", "Some Uploader")),
            OnlineRowPurpose.DISCOVERY,
        ).single()

        assertEquals("Adele" to "Rolling in the Deep", cleaned.artist to cleaned.title)
    }

    @Test
    fun `discovery credits the act in a fan upload and leaves catalog titles whole`() {
        val cleaned = SearchPipeline.cleanOnlineRows(
            listOf(
                track("upload", "TOKYOPILL - text me...", "Shinescythe"),
                track("catalog", "Not Just a Machine - Kara", "Some Composer")
                    .copy(youtubeInfo = YouTubeMusicResultInfo(resultType = "song")),
            ),
            OnlineRowPurpose.DISCOVERY,
        )

        assertEquals(
            listOf("TOKYOPILL" to "text me...", "Some Composer" to "Not Just a Machine - Kara"),
            cleaned.map { it.artist to it.title },
        )
    }

    private fun track(id: String, title: String, artist: String, seconds: Long = 230) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://www.youtube.com/watch?v=$id",
        title = title,
        artist = artist,
        durationMs = seconds * 1_000L,
        backend = StreamSource.NEWPIPE,
    )
}
