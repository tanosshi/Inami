package com.tanos.inami.network

import com.tanos.inami.network.lastfm.LastFmApiFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmApiJsonTest {
    @Test
    fun `retrofit base url ends with slash`() {
        assertTrue(LastFmApi.BASE_URL.endsWith("/"))
    }

    @Test
    fun `profile recent tracks and totals decode from last fm payloads`() {
        val user = LastFmApiFactory.json.decodeFromString(
            LastFmUserInfoResponse.serializer(),
            """
            {
              "user": {
                "name": "listener",
                "realname": "Listener Name",
                "playcount": "42",
                "image": [{"#text": "https://last.fm/avatar.gif", "size": "large"}],
                "unknown": "ignored"
              }
            }
            """.trimIndent(),
        )
        val recents = LastFmApiFactory.json.decodeFromString(
            LastFmRecentTracksResponse.serializer(),
            """
            {
              "recenttracks": {
                "track": [{
                  "name": "Now Playing",
                  "artist": {"#text": "Artist"},
                  "album": {"#text": "Album"},
                  "image": [{"#text": "https://last.fm/cover.gif", "size": "large"}],
                  "@attr": {"nowplaying": "true"}
                }],
                "@attr": {"total": "7"}
              }
            }
            """.trimIndent(),
        )
        val topArtists = LastFmApiFactory.json.decodeFromString(
            LastFmTopArtistsResponse.serializer(),
            """
            {
              "topartists": {
                "artist": [{"name": "Artist", "playcount": "8"}],
                "@attr": {"total": "3"}
              }
            }
            """.trimIndent(),
        )

        assertEquals("listener", user.user.name)
        assertEquals("Listener Name", user.user.realname)
        assertEquals("42", user.user.playcount)
        assertTrue(user.user.image.single().url.endsWith(".gif"))
        assertEquals("Artist", recents.recenttracks.tracks.single().artist.value())
        assertEquals("true", recents.recenttracks.tracks.single().attr?.nowplaying)
        assertEquals("7", recents.recenttracks.attr?.total)
        assertEquals("8", topArtists.topartists.artist.single().playcount)
        assertEquals("3", topArtists.topartists.attr?.total)
    }
}
