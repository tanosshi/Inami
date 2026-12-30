package com.tanos.inami.feature.player

import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.onlineSongId
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueSavePlanTest {

    private fun local(id: Long) = Song(id = id, title = "L$id", artist = "A", album = "", durationMs = 1000, sourceUri = "content://$id")

    private fun stream(url: String?, sourceUri: String = "stream://x") = Song(
        id = -(url?.hashCode()?.toLong() ?: 1L),
        title = "S",
        artist = "",
        album = "",
        durationMs = 2000,
        sourceUri = sourceUri,
        source = SongSource.STREAM,
        streamSourceUrl = url,
        streamSourceBackend = url?.let { StreamSource.NEWPIPE },
    )

    @Test
    fun `library songs keep play order and drop repeats`() {
        val plan = planQueueSave(listOf(local(3), local(1), local(3), local(2)))
        assertEquals(listOf(3L, 1L, 2L), plan.localSongIds)
        assertEquals(0, plan.skipped)
    }

    @Test
    fun `songs of picked folders are saved although their id is negative`() {
        val plan = planQueueSave(listOf(local(-5), local(3), local(-2_147_483_649)))
        assertEquals(listOf(-5L, 3L, -2_147_483_649L), plan.localSongIds)
        assertEquals(0, plan.skipped)
    }

    @Test
    fun `streams become online tracks keyed by video id`() {
        val plan = planQueueSave(
            listOf(
                stream("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
                stream("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=x"),
                stream("https://soundcloud.com/a/b"),
            ),
        )
        assertEquals(listOf("dQw4w9WgXcQ", "https://soundcloud.com/a/b"), plan.onlineTracks.map { it.sourceId })
        assertEquals(null, plan.onlineTracks[1].artist)
    }

    @Test
    fun `songs with no playlist row are skipped`() {
        val outside = local(onlineSongId("external:content://files/5"))
        val remote = Song(id = 9, title = "R", artist = "", album = "", durationMs = 0, sourceUri = "inami://dev/9", source = SongSource.REMOTE)
        val plan = planQueueSave(listOf(outside, remote, stream(url = null), local(4)))
        assertEquals(listOf(4L), plan.localSongIds)
        assertEquals(3, plan.skipped)
        assertEquals(1, plan.savable)
    }
}
