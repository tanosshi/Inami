package com.tanos.inami.network

import com.tanos.inami.network.lastfm.LastFmApiFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmHistoryModelsTest {

    @Test
    fun parsesPageWhereLastFmSendsTheOnlyTrackAsAnObject() {
        val response = LastFmApiFactory.json.decodeFromString<LastFmHistoryResponseDto>(
            """
            {
              "recenttracks": {
                "track": {
                  "name": "My Ordinary Life (Sped Up)",
                  "artist": {"#text": "10x", "mbid": ""},
                  "album": {"#text": "My Ordinary Life", "mbid": ""},
                  "@attr": {"nowplaying": "true"}
                },
                "@attr": {"user": "tanosshi", "page": "1", "perPage": "200", "totalPages": "0", "total": "0"}
              }
            }
            """.trimIndent(),
        ).toRecentTracksPage("tanosshi")

        assertTrue(response.tracks.isEmpty())
        assertTrue(response.hasNowPlaying)
        assertEquals(0, response.unreadableCount)
    }

    @Test
    fun parsesExtendedHistoryAndDropsNowPlayingItem() {
        val response = LastFmApiFactory.json.decodeFromString<LastFmHistoryResponseDto>(
            """
            {
              "recenttracks": {
                "track": [
                  {
                    "name": "Still playing",
                    "artist": {"#text": "Artist", "mbid": "artist-id"},
                    "album": {"#text": "Album", "mbid": "album-id"},
                    "@attr": {"nowplaying": "true"}
                  },
                  {
                    "name": "Finished",
                    "mbid": "track-id",
                    "url": "https://last.fm/track",
                    "loved": "1",
                    "artist": {"#text": "Artist", "mbid": "artist-id"},
                    "album": {"#text": "Album", "mbid": "album-id"},
                    "date": {"uts": "1700000000"}
                  }
                ],
                "@attr": {"user": "tanosshi", "page": "1", "perPage": "200", "totalPages": "3", "total": "401"}
              }
            }
            """.trimIndent(),
        ).toRecentTracksPage("tanosshi")

        assertTrue(response.hasNowPlaying)
        assertEquals(401L, response.total)
        assertEquals(3, response.totalPages)
        assertEquals(1, response.tracks.size)
        assertEquals("track-id", response.tracks.single().trackMbid)
        assertEquals(true, response.tracks.single().loved)
    }

    @Test
    fun normalHistoryResponseKeepsUnknownLovedState() {
        val response = LastFmApiFactory.json.decodeFromString<LastFmHistoryResponseDto>(
            """
            {"recenttracks":{"track":[{"name":"Track","artist":{"#text":"Artist"},"album":{"#text":""},"date":{"uts":"12"}}],"@attr":{"user":"u","page":"2","perPage":"1"}}}
            """.trimIndent(),
        ).toRecentTracksPage("u")

        assertFalse(response.hasNowPlaying)
        assertNull(response.tracks.single().loved)
        assertNull(response.tracks.single().albumName)
    }

    @Test
    fun realExtendedResponseNamesArtistsByName() {
        val response = LastFmApiFactory.json.decodeFromString<LastFmHistoryResponseDto>(
            """
            {"recenttracks":{"track":[{"name":"Song","loved":"0","artist":{"url":"https://www.last.fm/music/Band","name":"Band","image":[{"size":"small","#text":""}],"mbid":""},"album":{"mbid":"","#text":"Record"},"date":{"uts":"1700000000","#text":"14 Nov 2023, 22:13"}}],"@attr":{"user":"u","page":"1","perPage":"200","totalPages":"1","total":"1"}}}
            """.trimIndent(),
        ).toRecentTracksPage("u")

        assertEquals("Band", response.tracks.single().artistName)
        assertEquals("Record", response.tracks.single().albumName)
        assertEquals(0, response.unreadableCount)
    }

    @Test(expected = LastFmProviderException::class)
    fun providerErrorIsTyped() {
        LastFmApiFactory.json.decodeFromString<LastFmHistoryResponseDto>(
            """{"error":29,"message":"Rate limit exceeded"}""",
        ).toRecentTracksPage("u")
    }
}
