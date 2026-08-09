package com.tanos.inami.feature.shell.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistDetailSubtitleTest {

    @Test
    fun `offline subtitle omits online entry`() {
        assertEquals(
            "3 albums • 12 local",
            artistDetailSubtitle(
                albumCount = 3,
                localSongCount = 12,
                onlineSongCount = 0,
                showOnline = false,
            ),
        )
    }

    @Test
    fun `online subtitle includes online entry`() {
        assertEquals(
            "3 albums • 12 local • 4 online",
            artistDetailSubtitle(
                albumCount = 3,
                localSongCount = 12,
                onlineSongCount = 4,
                showOnline = true,
            ),
        )
    }
}
