package com.tanos.inami.feature.library.playlist

import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistTrackAppearanceTest {
    @Test
    fun `current playlist track uses bold title`() {
        assertEquals(FontWeight.Bold, playlistTrackFontWeight(isCurrent = true))
        assertEquals(FontWeight.Normal, playlistTrackFontWeight(isCurrent = false))
    }
}
