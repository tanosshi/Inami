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

    override suspend fun setFavorites(songIds: Collection<Long>, favorite: Boolean) {
        if (songIds.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY].orEmpty().toMutableSet()
            if (favorite) {
                songIds.forEach { current.add(it.toString()) }
            } else {
                songIds.forEach { current.remove(it.toString()) }
            }
            prefs[KEY] = current
        }
    }

    override suspend fun isFavorite(songId: Long): Boolean =
        observeFavorites().first().contains(songId)

    override fun observeFavoriteAlbums(): Flow<Set<Long>> = observeIds(ALBUM_KEY)

    override suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean) {
        setFavoriteId(ALBUM_KEY, albumId, favorite)
    }

    override fun observeFavoritePlaylists(): Flow<Set<Long>> = observeIds(PLAYLIST_KEY)

    override suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) {
        setFavoriteId(PLAYLIST_KEY, playlistId, favorite)
    }

    private fun observeIds(key: Preferences.Key<Set<String>>): Flow<Set<Long>> =
        dataStore.data.map { prefs -> prefs[key].orEmpty().mapNotNullTo(mutableSetOf()) { it.toLongOrNull() } }

    private suspend fun setFavoriteId(key: Preferences.Key<Set<String>>, id: Long, favorite: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[key].orEmpty().toMutableSet()
            if (favorite) current.add(id.toString()) else current.remove(id.toString())
            prefs[key] = current
        }
    }

    private companion object {
        val KEY = stringSetPreferencesKey("favorite_song_ids")
        val ALBUM_KEY = stringSetPreferencesKey("favorite_album_ids")
        val PLAYLIST_KEY = stringSetPreferencesKey("favorite_playlist_ids")
    }
}
