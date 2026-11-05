package com.tanos.inami.data.scan

import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.DuplicateKeepPreference
import com.tanos.inami.model.DuplicateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateResolverTest {

    private fun song(
        id: Long,
        title: String = "Song",
        artist: String = "Artist",
        durationMs: Long = 200_000L,
        bitrate: Int? = 320_000,
        year: Int? = null,
        artworkUri: String? = null,
        album: String = "",
    ) = SongEntity(
        id = id,
        mediaUri = "content://media/$id",
        isSafSourced = false,
        displayName = "$title.mp3",
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        year = year,
        mimeType = "audio/mpeg",
        sizeBytes = 1L,
        dateAddedSec = 0L,
        dateModifiedSec = 0L,
        bitrate = bitrate,
        artworkUri = artworkUri,
    )

    @Test
    fun `device file beats a better scoring online library row`() {
        val online = song(9, bitrate = 999_000, year = 2024, artworkUri = "https://x/cover.jpg", album = "Single")
            .copy(mediaUri = LibraryStreams.uriOf(StreamSource.NEWPIPE, "https://music.youtube.com/watch?v=abc&list=x"))
        val groups = resolveDuplicates(listOf(online, song(1, bitrate = 128_000)))
        assertEquals(1L, groups.single().keeperId)
    }

    @Test
    fun `online library uri round trips backend and source url`() {
        val url = "https://music.youtube.com/watch?v=abc&list=x y"
        val uri = LibraryStreams.uriOf(StreamSource.SOUNDCLOUD, url)
        assertTrue(LibraryStreams.isStream(uri))
        assertEquals(LibraryStreams.Target(StreamSource.SOUNDCLOUD, url), LibraryStreams.parse(uri))
        assertEquals(null, LibraryStreams.parse("content://media/external/audio/media/1"))
        assertTrue(LibraryStreams.isLibraryId(LibraryStreams.idOf("artist|title")))
        assertFalse(LibraryStreams.isLibraryId(1_000_377_106L))
    }

    @Test
    fun `same title artist and duration collapse to one keeper`() {
        val groups = resolveDuplicates(
            listOf(song(1, bitrate = 128_000), song(2, bitrate = 320_000)),
        )
        assertEquals(1, groups.size)
        assertEquals(2L, groups.single().keeperId)
        assertEquals(listOf(1L), groups.single().duplicateIds)
    }

    @Test
    fun `duration margin is inclusive at 2500ms and exclusive past it`() {
        val within = resolveDuplicates(
            listOf(song(1, durationMs = 200_000), song(2, durationMs = 202_500)),
        )
        assertEquals(1, within.size)

        val outside = resolveDuplicates(
            listOf(song(1, durationMs = 200_000), song(2, durationMs = 202_501)),
        )
        assertTrue(outside.isEmpty())
    }

    @Test
    fun `different artists never group`() {
        val groups = resolveDuplicates(
            listOf(song(1, artist = "A"), song(2, artist = "B")),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun `title and artist match is case and whitespace insensitive`() {
        val groups = resolveDuplicates(
            listOf(song(1, title = "Hello ", artist = "world"), song(2, title = "hello", artist = " World")),
        )
        assertEquals(1, groups.size)
    }

    @Test
    fun `bitrate tie falls to the copy with more metadata`() {
        val groups = resolveDuplicates(
            listOf(
                song(1, bitrate = 320_000),
                song(2, bitrate = 320_000, year = 2020, artworkUri = "art", album = "Album"),
            ),
        )
        assertEquals(2L, groups.single().keeperId)
    }

    @Test
    fun `full tie falls to the highest id deterministically`() {
        val groups = resolveDuplicates(listOf(song(1), song(2)))
        assertEquals(2L, groups.single().keeperId)
        // Order-independent.
        val reversed = resolveDuplicates(listOf(song(2), song(1)))
        assertEquals(2L, reversed.single().keeperId)
    }

    @Test
    fun `null bitrate loses to any bitrate`() {
        val groups = resolveDuplicates(
            listOf(song(1, bitrate = 96_000), song(2, bitrate = null)),
        )
        assertEquals(1L, groups.single().keeperId)
    }

    @Test
    fun `three copies keep one and hide two`() {
        val groups = resolveDuplicates(
            listOf(
                song(1, bitrate = 128_000, durationMs = 200_000),
                song(2, bitrate = 320_000, durationMs = 200_500),
                song(3, bitrate = 192_000, durationMs = 200_900),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(2L, groups.single().keeperId)
        assertEquals(setOf(1L, 3L), groups.single().duplicateIds.toSet())
    }

    @Test
    fun `distant durations split into separate clusters`() {
        val groups = resolveDuplicates(
            listOf(
                song(1, durationMs = 100_000),
                song(2, durationMs = 100_400),
                song(3, durationMs = 250_000),
                song(4, durationMs = 250_800),
            ),
        )
        assertEquals(2, groups.size)
    }

    @Test
    fun `unique songs produce no groups`() {
        val groups = resolveDuplicates(
            listOf(song(1, title = "One"), song(2, title = "Two"), song(3, title = "Three")),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun `remaster and edition tags match the plain title`() {
        val groups = resolveDuplicates(
            listOf(
                song(1, title = "Song Title (Remastered)"),
                song(2, title = "Song Title (2024 Remaster)"),
                song(3, title = "Song title - Remastered"),
                song(4, title = "Song Title"),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(3, groups.single().duplicateIds.size)
    }

    @Test
    fun `similar titles with different lengths are separate versions`() {
        val groups = resolveDuplicates(
            listOf(song(1, title = "Song (Remastered)", durationMs = 200_000), song(2, title = "Song", durationMs = 260_000)),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun `similar title matching can be turned off`() {
        val groups = resolveDuplicates(
            listOf(song(1, title = "Song (Remastered)"), song(2, title = "Song")),
            DuplicateRules(matchSimilarTitles = false),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun `quality tie keeps the bracketed title`() {
        val groups = resolveDuplicates(listOf(song(1, title = "Song (Remastered)"), song(2, title = "Song - Remastered")))
        assertEquals(1L, groups.single().keeperId)
    }

    @Test
    fun `featured credits and artist case do not split a song`() {
        val groups = resolveDuplicates(
            listOf(song(1, title = "Song", artist = "ABC"), song(2, title = "Song (feat. X)", artist = "abc feat. X")),
        )
        assertEquals(1, groups.size)
    }

    @Test
    fun `most complete preference outranks bitrate`() {
        val groups = resolveDuplicates(
            listOf(song(1, bitrate = 320_000), song(2, bitrate = 128_000, year = 2020, artworkUri = "art", album = "A")),
            DuplicateRules(keep = DuplicateKeepPreference.MOST_COMPLETE),
        )
        assertEquals(2L, groups.single().keeperId)
    }
}
