package com.tanos.inami.app

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySettingsRulesTest {
    @Test
    fun duplicateRuleKeepsBestAudioAndStableOrder() {
        val low = Song(1, "Song!", "Artist", "Album", 180_000, sourceUri = "low", bitrate = 128_000)
        val other = Song(2, "Other", "Artist", "Album", 200_000, sourceUri = "other")
        val high = Song(3, "song", "artist", "album", 180_600, sourceUri = "high", bitrate = 320_000)
        assertEquals(listOf(3L, 2L), listOf(low, other, high).withoutDuplicateSongs().map(Song::id))
    }
}
