package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Song
import com.tanos.inami.model.SongPlayCount
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastScrollLabelFormatterTest {

    @Test
    fun `unicode bucket keeps grapheme scripts and groups digits`() {
        assertEquals("É", unicodeBucket("  …éclair", Locale.FRENCH))
        assertEquals("あ", unicodeBucket("あお", Locale.JAPANESE))
        assertEquals("#", unicodeBucket("7 rings", Locale.US))
        assertEquals("?", unicodeBucket("   ", Locale.US))
    }

    @Test
    fun `track formatter covers numeric and position modes`() {
        val song = song()
        val stats = SongPlayCount(song.id, song.title, playCount = 1_250, lastPlayedSec = 1_700_000_000)

        assertEquals("1.3K plays", label(song, LibrarySortField.MOST_PLAYED, stats))
        assertEquals("2024", label(song, LibrarySortField.YEAR, stats))
        assertEquals("3:05", label(song, LibrarySortField.DURATION, stats))
        assertEquals("7", label(song, LibrarySortField.TRACK_NUMBER, stats))
        assertEquals("12 MB", label(song, LibrarySortField.FILE_SIZE, stats))
        assertEquals("4 / 10", label(song, LibrarySortField.SHUFFLED, stats))
    }

    @Test
    fun `track formatter uses active text field`() {
        val song = song()

        assertEquals("T", label(song, LibrarySortField.TITLE))
        assertEquals("A", label(song, LibrarySortField.ARTIST))
        assertEquals("R", label(song, LibrarySortField.ALBUM))
        assertEquals("Never", label(song, LibrarySortField.LAST_PLAYED))
    }

    @Test
    fun `drag mapping reaches both ends and maps lazy headers`() {
        assertEquals(0, fastScrollIndex(0f, 100))
        assertEquals(50, fastScrollIndex(0.5f, 101))
        assertEquals(99, fastScrollIndex(1f, 100))
        assertEquals(0f, fastScrollFraction(0, 100), 0f)
        assertEquals(1f, fastScrollFraction(99, 100), 0f)
        assertEquals(4, closestItemIndex(lazyIndex = 5, itemCount = 10) { it + 1 })
        assertEquals(0f, fastScrollThumbX(4f, trackWidthPx = 400f, thumbWidthPx = 8f, insetPx = 2f), 0f)
        assertEquals(-22f, fastScrollThumbX(28f, trackWidthPx = 400f, thumbWidthPx = 8f, insetPx = 2f), 0f)
        assertEquals(-244f, fastScrollThumbX(250f, trackWidthPx = 400f, thumbWidthPx = 8f, insetPx = 2f), 0f)
        assertEquals(-388f, fastScrollThumbX(900f, trackWidthPx = 400f, thumbWidthPx = 8f, insetPx = 2f), 0f)

        assertFalse(fastScrollPreviewFlipped(100f, 120f, 40f, 400f, 8f, 16f, flipped = false))
        assertTrue(fastScrollPreviewFlipped(250f, 120f, 40f, 400f, 8f, 16f, flipped = false))
        assertTrue(fastScrollPreviewFlipped(230f, 120f, 40f, 400f, 8f, 16f, flipped = true))
        assertFalse(fastScrollPreviewFlipped(200f, 120f, 40f, 400f, 8f, 16f, flipped = true))

        assertEquals(-46f, fastScrollPreviewX(0f, 6f, 120f, 40f, side = 0f), 0f)
        assertEquals(0f, fastScrollPreviewX(0f, 6f, 120f, 40f, side = 1f), 0f)
        assertEquals(-140f, fastScrollPreviewX(-294f, 6f, 120f, 40f, side = 1f), 0f)
    }

    private fun label(
        song: Song,
        field: LibrarySortField,
        stats: SongPlayCount? = null,
    ): String = trackFastScrollLabel(
        song = song,
        field = field,
        index = 3,
        totalCount = 10,
        playStats = stats,
        locale = Locale.US,
    )

    private fun song() = Song(
        id = 1,
        title = "Track",
        artist = "Artist",
        album = "Record",
        durationMs = 185_000,
        trackNumber = 7,
        year = 2024,
        artworkUri = null,
        sourceUri = "file:///track.mp3",
        sizeBytes = 12L * 1_024L * 1_024L,
        dateAddedSec = 1_700_000_000,
    )
}
