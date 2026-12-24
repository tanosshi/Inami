package com.tanos.inami.feature.library.browse

import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.model.Artist
import org.junit.Assert.assertEquals
import org.junit.Test

class FavouriteArtistsTest {
    @Test
    fun `liked artists take the library's name, picture and count when they are in it`() {
        val liked = listOf(FavoriteArtist("mars argo", "online.jpg"), FavoriteArtist("Only Online", "web.jpg"))
        val library = listOf(Artist(4, "Mars Argo", trackCount = 7, imageUri = "local.jpg"), Artist(5, "Someone Else"))

        assertEquals(
            listOf(
                FavouriteArtistUi("marsargo", "Mars Argo", "local.jpg", libraryId = 4, songCount = 7),
                FavouriteArtistUi("onlyonline", "Only Online", "web.jpg"),
            ),
            favouriteArtistRows(liked, library),
        )
    }
}
