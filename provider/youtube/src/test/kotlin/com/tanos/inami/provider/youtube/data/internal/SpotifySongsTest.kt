package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.database.SpotifySongMatchDao
import com.tanos.inami.database.SpotifySongMatchEntity
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class SpotifySongsTest {
    private val saved = object : SpotifySongMatchDao {
        val rows = ConcurrentHashMap<String, SpotifySongMatchEntity>()
        override suspend fun get(spotifyUri: String) = rows[spotifyUri]
        override suspend fun upsert(match: SpotifySongMatchEntity) {
            rows[match.spotifyUri] = match
        }
    }
    private var searches = 0
    private var nowSec = 1_000L
    private var answer: Result<List<RemoteTrack>> = Result.success(listOf(track("video000001", "https://music.youtube.com/watch?v=video000001")))
    private val song = track("spotify:track:0000000000000000000001", "https://open.spotify.com/track/0000000000000000000001")
        .copy(thumbnailUrl = "cover", namedByCatalog = true)

    private fun TestScope.songs() = SpotifySongs(
        matches = saved,
        scope = backgroundScope,
        searchSongs = { _, _ ->
            searches++
            yield()
            answer
        },
        searchVideos = { _, _ -> answer },
        nowSec = { nowSec },
    )

    @Test
    fun `a song is searched once and keeps its Spotify names`() = runTest {
        val songs = songs()
        val found = List(4) { async { songs.recordingOf(song).getOrThrow() } }.awaitAll()
        assertEquals(setOf("video000001"), found.map { it?.sourceId }.toSet())
        assertEquals("cover", found.first()?.thumbnailUrl)
        val before = searches
        assertEquals("video000001", songs().recordingOf(song).getOrThrow()?.sourceId)
        assertEquals(before, searches)
    }

    @Test
    fun `a song YouTube Music lacks is looked for again a day later`() = runTest {
        answer = Result.success(emptyList())
        assertNull(songs().recordingOf(song).getOrThrow())
        val before = searches
        nowSec += 3_600
        assertNull(songs().recordingOf(song).getOrThrow())
        assertEquals(before, searches)

        nowSec += 24 * 3_600
        answer = Result.success(listOf(track("video000001", "https://music.youtube.com/watch?v=video000001")))
        assertEquals("video000001", songs().recordingOf(song).getOrThrow()?.sourceId)
    }

    @Test
    fun `a failed search is not remembered as a missing song`() = runTest {
        answer = Result.failure(IOException("offline"))
        assertTrue(songs().recordingOf(song).isFailure)
        assertTrue(saved.rows.isEmpty())
    }

    @Test
    fun `other songs play as they are`() = runTest {
        val own = track("video000009", "https://music.youtube.com/watch?v=video000009")
        assertEquals(own, songs().recordingOf(own).getOrThrow())
        assertEquals(0, searches)
    }

    private fun track(id: String, url: String) =
        RemoteTrack(sourceId = id, sourceUrl = url, title = "Song", artist = "Artist", durationMs = 200_000, backend = StreamSource.NEWPIPE)
}
