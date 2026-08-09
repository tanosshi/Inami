package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySortFilterTest {

    @Test
    fun `filters combine with and semantics`() {
        val songs = listOf(
            song(1, "Same", added = 200_000),
            song(2, "Same", added = 200_000),
            song(3, "Other", added = 1),
        )
        val state = LibrarySortFilterState(
            filters = setOf(
                LibraryFilterOption.LIKED,
                LibraryFilterOption.NEVER_PLAYED,
                LibraryFilterOption.DUPLICATES,
            ),
        )

        val result = filterLibrarySongs(
            songs = songs,
            state = state,
            favoriteIds = setOf(1, 2),
            playedIds = setOf(2),
            nowEpochSeconds = 200_000,
        )

        assertEquals(listOf(1L), result.map(Song::id))
    }

    @Test
    fun `filters combine with or semantics`() {
        val songs = listOf(
            song(1, "Liked", added = 1),
            song(2, "Played", added = 1),
            song(3, "Never played", added = 1),
        )
        val state = LibrarySortFilterState(
            filters = setOf(
                LibraryFilterOption.LIKED,
                LibraryFilterOption.NEVER_PLAYED,
            ),
            filterMode = LibraryFilterMode.OR,
        )

        val result = filterLibrarySongs(
            songs = songs,
            state = state,
            favoriteIds = setOf(1),
            playedIds = setOf(1, 2),
            nowEpochSeconds = 1,
        )

        assertEquals(listOf(1L, 3L), result.map(Song::id))
    }

    @Test
    fun `date filters use local epoch day boundaries`() {
        val now = 10 * 86_400L + 100L
        val songs = listOf(
            song(1, "Today", added = 10 * 86_400L),
            song(2, "Yesterday", added = 9 * 86_400L),
        )

        val result = filterLibrarySongs(
            songs,
            LibrarySortFilterState(filters = setOf(LibraryFilterOption.ADDED_TODAY)),
            emptySet(),
            emptySet(),
            now,
        )

        assertEquals(listOf(1L), result.map(Song::id))
    }

    @Test
    fun `sort choices split into primary and overflow pages`() {
        val choices = LibrarySortField.entries
        val primary = sortChoicesPage(choices, showingMore = false)
        val overflow = sortChoicesPage(choices, showingMore = true)

        assertEquals(5, primary.size)
        assertEquals(choices, primary + overflow)
    }

    @Test
    fun `short sort choices stay together on both pages`() {
        val choices = LibrarySortField.entries.take(4)

        assertEquals(choices, sortChoicesPage(choices, showingMore = false))
        assertEquals(choices, sortChoicesPage(choices, showingMore = true))
    }

    @Test
    fun `date added preset is descending and keeps filters`() {
        val current = LibrarySortFilterState(
            field = LibrarySortField.TITLE,
            filters = setOf(LibraryFilterOption.LIKED),
        )

        val preset = current.withDateAddedSortPreset()

        assertEquals(LibrarySortField.DATE_ADDED, preset.field)
        assertEquals(LibrarySortDirection.DESCENDING, preset.direction)
        assertEquals(current.filters, preset.filters)
    }

    @Test
    fun `indicator ignores basic sorts and marks advanced sort or filters`() {
        assertFalse(LibrarySortFilterState(field = LibrarySortField.TITLE).hasActiveSortOrFilter())
        assertFalse(LibrarySortFilterState(field = LibrarySortField.ARTIST).hasActiveSortOrFilter())
        assertFalse(LibrarySortFilterState(field = LibrarySortField.ALBUM).hasActiveSortOrFilter())
        assertTrue(LibrarySortFilterState(field = LibrarySortField.DATE_ADDED).hasActiveSortOrFilter())
        assertTrue(
            LibrarySortFilterState(
                filters = setOf(LibraryFilterOption.LIKED),
            ).hasActiveSortOrFilter(),
        )
    }

    private fun song(id: Long, title: String, added: Long) = Song(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 1,
        sourceUri = "content://$id",
        dateAddedSec = added,
    )
}
