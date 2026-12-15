package com.tanos.inami.feature.library.home

import com.tanos.inami.data.StreamedPlay
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tanos.inami.model.isOnlineSongId
import com.tanos.inami.model.onlineTrackKey

class HomeOnlineBlendTest {
    private fun song(id: Long) = Song(id = id, title = "Song $id", artist = "Artist $id", album = "Album", durationMs = 0, sourceUri = "")

    private fun online(title: String, weight: Float) = OnlineHomeTrack(
        key = onlineTrackKey(title, "Online"),
        title = title,
        artist = "Online",
        weight = weight,
        origins = setOf(HomeDataSource.YOUTUBE_MUSIC),
    )

    @Test
    fun everyThirdSlotIsOnlineEvenWithAWellPlayedLibrary() {
        val library = (1L..20L).map(::song)
        val blended = blendOnlineIntoSongs(library, listOf(online("A", 0.2f), online("B", 0.9f)), limit = 9)

        assertEquals(9, blended.size)
        assertTrue(isOnlineSongId(blended[2].id))
        assertTrue(isOnlineSongId(blended[5].id))
        assertEquals("B", blended[2].title)
        assertEquals(listOf(1L, 2L, 3L, 4L), blended.filterNot { isOnlineSongId(it.id) }.take(4).map(Song::id))
    }

    private fun remote(title: String) = RemoteTrack(sourceId = title, sourceUrl = "https://x/$title", title = title, artist = "Online", backend = StreamSource.NEWPIPE)

    private fun played(title: String, playCount: Int, lastPlayedSec: Long) =
        StreamedPlay(title = title, artist = "Online", sourceUrl = "https://x/$title", playCount = playCount, lastPlayedSec = lastPlayedSec)

    @Test
    fun allTimeDropsRecentHistoryAndRanksLikedSongs() {
        val tracks = youTubeHomeTracks(listOf(remote("Recent")), listOf(remote("Liked")), HomeRange.ALL_TIME.recency)
        assertEquals(listOf("Liked"), tracks.map(OnlineHomeTrack::title))
    }

    @Test
    fun aWeekIsOnlyRecentHistory() {
        val tracks = youTubeHomeTracks(listOf(remote("Recent")), listOf(remote("Liked")), HomeRange.WEEK.recency)
        assertEquals(listOf("Recent"), tracks.map(OnlineHomeTrack::title))
    }

    @Test
    fun aLikedSongPlayedLatelyOutranksPlainHistory() {
        val tracks = youTubeHomeTracks(listOf(remote("Plain"), remote("Loved")), listOf(remote("Loved")), HomeRange.MONTH.recency)
        assertEquals("Loved", tracks.maxBy(OnlineHomeTrack::weight).title)
    }

    @Test
    fun streamedPlaysOutsideTheRangeAreLeftOut() {
        val plays = listOf(played("Old", playCount = 50, lastPlayedSec = 100), played("New", playCount = 2, lastPlayedSec = 1_000))
        assertEquals(listOf("New"), streamedHomeTracks(plays, sinceSec = 500).map(OnlineHomeTrack::title))
        assertEquals(2, streamedHomeTracks(plays, sinceSec = null).size)
    }

    @Test
    fun onlineCopiesOfLibrarySongsAreSkipped() {
        val library = listOf(song(1))
        val duplicate = online("Song 1", 1f).copy(key = onlineTrackKey("Song 1", "Artist 1"))
        assertEquals(listOf(1L), blendOnlineIntoSongs(library, listOf(duplicate), limit = 5).map(Song::id))
    }

    @Test
    fun youtubePicksKeepTheirAlbumAndTheSourceNameOnlyFillsIn() {
        val picked = youTubeHomeTracks(listOf(remote("Recent").copy(album = "Actual Album")), emptyList()).single()

        assertEquals("Actual Album", picked.album)
        assertEquals("Actual Album", picked.toHomeSong().album)
        assertEquals(HomeDataSource.YOUTUBE_MUSIC.label, picked.copy(album = null).toHomeSong().album)
    }

    @Test
    fun catalogCleaningKeepsThePicksIdentityAndMarksOnlyRealChanges() {
        val pick = online("Raw upload", weight = 0.4f)
        val cleaned = RemoteTrack(
            sourceId = "Raw upload",
            sourceUrl = "https://x/Raw upload",
            title = "Song",
            artist = "Real Artist",
            album = "Record",
            thumbnailUrl = "cover",
            backend = StreamSource.NEWPIPE,
        )
        val polished = pick.polishedFrom(cleaned)

        assertEquals(pick.key, polished.key)
        assertEquals(pick.weight, polished.weight, 0f)
        assertEquals("Song", polished.title)
        assertEquals("Real Artist", polished.artist)
        assertEquals("Record", polished.album)
        assertTrue(polished.polished)
        assertFalse(
            pick.polishedFrom(cleaned.copy(title = pick.title, artist = pick.artist, album = null, thumbnailUrl = null)).polished,
        )
    }

    @Test
    fun polishedNamesLandOnTheSamePickWithoutMovingIt() {
        val pick = online("Raw upload", weight = 0.4f)
        val polished = pick.polishedFrom(
            RemoteTrack(sourceId = "id", sourceUrl = "https://x", title = "Song", artist = "Real Artist", backend = StreamSource.NEWPIPE),
        )
        val merged = listOf(pick).withPolished(mapOf(pick.key to polished)).single()

        assertEquals(pick.songId, merged.songId)
        assertEquals(pick.key, merged.key)
        assertEquals(pick.weight, merged.weight, 0f)
        assertEquals(setOf(HomeDataSource.YOUTUBE_MUSIC), merged.origins)
        assertEquals("Song", merged.title)
        assertEquals("Real Artist", merged.artist)
    }
}
