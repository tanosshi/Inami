package com.tanos.inami.feature.library.picker

import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.feature.library.MainDispatcherRule
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SongPickerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `favourites take the picked artist and album, not their songs`() = runTest(mainDispatcherRule.dispatcher) {
        val favorites = mockk<FavoritesRepository>(relaxed = true) {
            every { observeFavorites() } returns flowOf(emptySet())
            every { observeFavoriteAlbums() } returns flowOf(emptySet())
            every { observeFavoriteArtists() } returns flowOf(emptyList())
        }
        val music = mockk<MusicRepository>(relaxed = true) {
            every { observeArtists(any<com.tanos.inami.model.SortOrder>()) } returns flowOf(emptyList())
            every { observeAlbums(any()) } returns flowOf(emptyList())
        }
        val viewModel = SongPickerViewModel(music, favorites, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))
        viewModel.bind(SongPickerTarget.Favourites)

        viewModel.toggleArtist(Artist(4, "Mars Argo", imageUri = "a.jpg"))
        viewModel.toggleAlbum(mockk<Album> { every { id } returns 9 })
        advanceUntilIdle()
        assertEquals(2, viewModel.pickedEntityCount.value)
        viewModel.save()
        advanceUntilIdle()

        coVerify { favorites.setArtistsFavorite(listOf(FavoriteArtist("Mars Argo", "a.jpg")), true) }
        coVerify { favorites.setAlbumFavorite(9, true) }
        coVerify { favorites.setFavorites(emptyList(), true) }
        assertEquals(0, viewModel.pickedEntityCount.value)
    }
}
