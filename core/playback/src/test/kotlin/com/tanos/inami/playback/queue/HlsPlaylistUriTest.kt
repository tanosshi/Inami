package com.tanos.inami.playback.queue

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistUriTest {
    @Test
    fun soundCloudPlaylistWithQueryIsHls() {
        assertTrue(
            isHlsPlaylistUri(
                "https://playback.media-streaming.soundcloud.cloud/pMO5fMfhzMeK/aac_96k/bb43/playlist.m3u8" +
                    "?expires=1792123103&Policy=eyJTdGF0ZW1lbnQiOlt7",
            ),
        )
        assertTrue(isHlsPlaylistUri("https://example.com/master.M3U8#t=3"))
    }

    @Test
    fun progressiveFilesAreNot() {
        assertFalse(isHlsPlaylistUri("https://example.com/audio.m4a?sig=m3u8"))
        assertFalse(isHlsPlaylistUri("content://media/external/audio/media/4173"))
    }
}
