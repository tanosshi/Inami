package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Album
import com.tanos.inami.model.ReleaseYears
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseYearSortTest {
    private val albums = listOf(album(1, null), album(2, 1994), album(3, 2016))

    private fun album(id: Long, year: Int?) = Album(id, "Album $id", artistId = null, artistName = "Artist", year = year)

    @Test
    fun `albums without a year come last in both directions`() {
        fun sorted(direction: LibrarySortDirection) =
            sortAlbums(albums, LibrarySortFilterState(LibrarySortField.YEAR, direction), emptyMap(), 1L).map(Album::id)
        assertEquals(listOf(2L, 3L, 1L), sorted(LibrarySortDirection.ASCENDING))
        assertEquals(listOf(3L, 2L, 1L), sorted(LibrarySortDirection.DESCENDING))
    }

    @Test
    fun `picking the year sort starts with the newest and years only stay where they apply`() {
        val state = LibrarySortFilterState(releaseYears = ReleaseYears(setOf(1990))).withField(LibrarySortField.YEAR)
        assertEquals(LibrarySortDirection.DESCENDING, state.direction)
        assertTrue(state.hasActiveSortOrFilter())
        assertFalse(state.validFor(LibraryEntityType.ALBUMS, false).releaseYears.isEmpty)
        assertTrue(state.validFor(LibraryEntityType.ARTISTS, false).releaseYears.isEmpty)
    }
}
