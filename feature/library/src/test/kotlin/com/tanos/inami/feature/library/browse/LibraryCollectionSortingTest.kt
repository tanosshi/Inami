package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryCollectionSortingTest {
    private val albums = listOf(
        Album(id = 1, name = "beta", artistId = 1, artistName = "Zed", year = 2001),
        Album(id = 2, name = "Alpha", artistId = 2, artistName = "Amy", year = 1999),
        Album(id = 3, name = "Gamma", artistId = 3, artistName = "Moe", year = 2010, mergedIds = listOf(3, 7)),
    )

    @Test
    fun albumsFollowTheChosenFieldAndDirection() {
        assertEquals(listOf(2L, 1L, 3L), sortAlbums(albums, state(LibrarySortField.TITLE), emptyMap(), 1).ids())
        assertEquals(listOf(2L, 3L, 1L), sortAlbums(albums, state(LibrarySortField.ARTIST), emptyMap(), 1).ids())
        assertEquals(
            listOf(3L, 1L, 2L),
            sortAlbums(albums, state(LibrarySortField.YEAR, LibrarySortDirection.DESCENDING), emptyMap(), 1).ids(),
        )
        assertEquals(listOf(1L, 2L, 3L), sortAlbums(albums, state(LibrarySortField.DATE_ADDED), emptyMap(), 1).ids())
    }

    @Test
    fun usuallyPlayedNowAddsUpMergedAlbumsAndIgnoresDirection() {
        val scores = mapOf(1L to 2.0, 3L to 1.0, 7L to 1.5)
        val ascending = sortAlbums(albums, state(LibrarySortField.USUALLY_PLAYED_NOW), scores, 1)
        val descending = sortAlbums(
            albums,
            state(LibrarySortField.USUALLY_PLAYED_NOW, LibrarySortDirection.DESCENDING),
            scores,
            1,
        )

        assertEquals(listOf(3L, 1L, 2L), ascending.ids())
        assertEquals(ascending, descending)
    }

    @Test
    fun artistsWithoutHabitsFallBackToNames() {
        val artists = listOf(Artist(id = 1, name = "beta"), Artist(id = 2, name = "alpha"), Artist(id = 3, name = "Gamma"))

        val sorted = sortArtists(artists, state(LibrarySortField.USUALLY_PLAYED_NOW), mapOf(3L to 0.4), 1)

        assertEquals(listOf(3L, 2L, 1L), sorted.map(Artist::id))
    }

    @Test
    fun shuffleIsStableForOneSeed() {
        val first = sortAlbums(albums, state(LibrarySortField.SHUFFLED), emptyMap(), 42)
        val again = sortAlbums(albums.reversed(), state(LibrarySortField.SHUFFLED), emptyMap(), 42)

        assertEquals(first, again)
    }

    private fun state(
        field: LibrarySortField,
        direction: LibrarySortDirection = LibrarySortDirection.ASCENDING,
    ) = LibrarySortFilterState(field = field, direction = direction)

    private fun List<Album>.ids() = map(Album::id)
}
