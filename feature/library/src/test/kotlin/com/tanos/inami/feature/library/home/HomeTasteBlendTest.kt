package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.LastFmTasteArtist
import com.tanos.inami.model.LastFmTasteProfile
import com.tanos.inami.model.LastFmTasteTag
import com.tanos.inami.model.LastFmTasteTrack
import com.tanos.inami.model.Song
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTasteBlendTest {

    @Test
    fun `last fm taste maps onto library artists and songs by name`() = runTest {
        val index = libraryArtistIndex(listOf(Artist(id = 1, name = "Röyksopp"), Artist(id = 2, name = "M83")))
        val songs = mapOf(
            2L to listOf(song(10, "Midnight City", "M83"), song(11, "Wait", "M83")),
        )
        val taste = LastFmTasteProfile(
            tracks = listOf(LastFmTasteTrack("Midnight City", "M83", plays = 300, weight = 1f)),
            artists = listOf(
                LastFmTasteArtist("m83", plays = 900, weight = 1f),
                LastFmTasteArtist("Not In Library", plays = 800, weight = 0.9f),
            ),
        )

        val match = matchTasteToLibrary(taste, index) { songs[it].orEmpty() }

        assertEquals(mapOf(10L to 1f), match.songWeights)
        assertEquals(setOf(2L), match.artists.keys)
    }

    @Test
    fun `songs both sources agree on rank first and local order survives without last fm`() {
        val local = listOf(1L, 2L, 3L)

        assertEquals(local, blendRankedSongs(local, emptyMap()))
        assertEquals(3L, blendRankedSongs(local, mapOf(3L to 1f, 9L to 0.2f)).first())
        assertTrue(9L in blendRankedSongs(local, mapOf(9L to 0.2f)))
    }

    @Test
    fun `artists are ordered by their biggest play count from either source`() {
        val blended = blendArtistPlays(
            localPlays = mapOf(1L to 10, 2L to 40, 3L to 900),
            lastFm = mapOf(
                1L to LastFmTasteArtist("A", plays = 500, weight = 1f),
                4L to LastFmTasteArtist("D", plays = 1_200, weight = 0.4f),
            ),
            limit = 8,
        )

        assertEquals(listOf(4L to 1_200, 3L to 900, 1L to 500, 2L to 40), blended)
    }

    @Test
    fun `last fm tags fill library genres and add the ones the library lacks`() {
        val weights = lastFmGenrePlays(
            tags = listOf(LastFmTasteTag("hip-hop", 1f), LastFmTasteTag("shoegaze", 0.5f)),
            genres = listOf(Genre(id = 1, name = "Hip Hop", trackCount = 20)),
            localPlays = listOf(GenrePlayCount("Hip Hop", 50)),
        )

        assertEquals(listOf(GenrePlayCount("Hip Hop", 50)), weights.library)
        assertEquals(listOf(GenrePlayCount("Shoegaze", 25)), weights.external)
    }

    @Test
    fun `external genres join the cloud with negative ids`() {
        val tags = buildHomeGenreCloudTags(
            genres = listOf(Genre(id = 1, name = "Pop", trackCount = 10)),
            histogram = listOf(GenrePlayCount("Shoegaze", 40)),
            externalGenres = listOf(GenrePlayCount("Shoegaze", 40)),
        )

        val external = tags.single { it.name == "Shoegaze" }
        assertTrue(isExternalGenre(external.genreId))
    }

    @Test
    fun `history keeps scrobbles that are not the same listen as a device play`() {
        val device = listOf(entry("d", "Song", "Band", playedAt = 1_000_000L))
        val scrobbles = listOf(
            entry("s1", "Song", "Band", playedAt = 1_060_000L, lastFm = true),
            entry("s2", "Other", "Band", playedAt = 1_060_000L, lastFm = true),
        )

        assertEquals(listOf("d", "s2"), mergeRecentHistory(device, scrobbles).map { it.stableKey })
    }

    @Test
    fun `most played takes the bigger count and appends last fm only tracks`() {
        val device = listOf(entry("d", "Song", "Band", plays = 3))
        val lastFm = listOf(entry("l1", "Song", "Band", plays = 80, lastFm = true), entry("l2", "New", "Band", plays = 5, lastFm = true))

        val merged = mergeMostPlayedHistory(device, lastFm)
        assertEquals(80, merged.first().playCount)
        assertEquals(listOf("d", "l2"), merged.map { it.stableKey })
    }

    private fun entry(key: String, title: String, artist: String, playedAt: Long? = null, plays: Int? = null, lastFm: Boolean = false) =
        HistoryEntryUi(
            stableKey = key,
            songId = if (lastFm) LAST_FM_SONG_ID else 1L,
            title = title,
            artist = artist,
            album = null,
            artwork = null,
            trailingInfo = "",
            playCount = plays,
            playedAtMillis = playedAt,
            fromLastFm = lastFm,
        )

    @Test
    fun `all time brings unplayed favourites in while a week only lifts played ones`() {
        val favourites = setOf(1L, 2L, 3L)
        val week = favouriteWeights(favourites, ranked = listOf(1L, 9L), recency = 1f, daySeed = 7L, limit = 12)
        assertEquals(setOf(1L), week.keys)

        val allTime = favouriteWeights(favourites, ranked = listOf(1L, 9L), recency = 0f, daySeed = 7L, limit = 12)
        assertEquals(favourites, allTime.keys)
        assertTrue(allTime.getValue(1L) > allTime.getValue(2L))
    }

    @Test
    fun `unplayed favourites are capped and rotate by day`() {
        val favourites = (1L..100L).toSet()
        val today = favouriteWeights(favourites, ranked = emptyList(), recency = 0f, daySeed = 1L, limit = 12)
        val tomorrow = favouriteWeights(favourites, ranked = emptyList(), recency = 0f, daySeed = 2L, limit = 12)
        assertEquals(12, today.size)
        assertTrue(today.keys != tomorrow.keys)
    }

    private fun song(id: Long, title: String, artist: String) =
        Song(id = id, title = title, artist = artist, album = "", durationMs = 0L, sourceUri = "content://$id")
}
