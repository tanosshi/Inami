package com.tanos.inami.data.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tanos.inami.data.FavoritesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FavoritesRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : FavoritesRepository {

    override fun observeFavorites(): Flow<Set<Long>> =
        dataStore.data.map { prefs -> prefs[KEY].orEmpty().mapNotNullTo(mutableSetOf()) { it.toLongOrNull() } }

    override suspend fun setFavorite(songId: Long, favorite: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[KEY].orEmpty().toMutableSet()
            if (favorite) current.add(songId.toString()) else current.remove(songId.toString())
            prefs[KEY] = current
        }
    }

    override suspend fun isFavorite(songId: Long): Boolean =
        observeFavorites().first().contains(songId)

    private companion object {
        val KEY = stringSetPreferencesKey("favorite_song_ids")
    }
}
