package com.tanos.inami.feature.profile

import com.tanos.inami.model.LastFmRecentTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProfileUiKeysTest {

    @Test
    fun `recent track key survives content copies and separates plays`() {
        val track = LastFmRecentTrack(
            name = "Song",
            artist = "Artist",
            album = "Album",
            playedAtEpochSec = 100,
        )

        assertEquals(recentTrackStableKey(track), recentTrackStableKey(track.copy()))
        assertNotEquals(recentTrackStableKey(track), recentTrackStableKey(track.copy(playedAtEpochSec = 101)))
    }
}
