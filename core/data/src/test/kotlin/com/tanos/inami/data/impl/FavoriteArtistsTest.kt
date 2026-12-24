package com.tanos.inami.data.impl

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.data.FavoriteArtist
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FavoriteArtistsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `an artist is liked once whatever the spelling and can be unliked`() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.newFile("likes.preferences_pb").also { it.delete() } }
        val repository = FavoritesRepositoryImpl(store)

        repository.setArtistsFavorite(listOf(FavoriteArtist("Mars Argo", "https://img/1")), favorite = true)
        repository.setArtistsFavorite(listOf(FavoriteArtist("MARS-ARGO"), FavoriteArtist("Beyonc\u00e9")), favorite = true)
        assertEquals(listOf("Beyonc\u00e9", "MARS-ARGO"), repository.observeFavoriteArtists().first().map { it.name })

        repository.setArtistsFavorite(listOf(FavoriteArtist("beyonce")), favorite = false)
        assertEquals(listOf(FavoriteArtist("MARS-ARGO")), repository.observeFavoriteArtists().first())
    }
}
