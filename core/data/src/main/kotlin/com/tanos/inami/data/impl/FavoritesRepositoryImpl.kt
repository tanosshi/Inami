package com.tanos.inami.data.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.data.FavoritesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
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

    /** In one step, so nothing sees the song without its like in between. */
    suspend fun moveFavorite(fromId: Long, toId: Long) {
        dataStore.edit { prefs ->
            val current = prefs[KEY].orEmpty()
            if (fromId.toString() in current) prefs[KEY] = current - fromId.toString() + toId.toString()
        }
    }

    /** For songs that all get another number at once. */
    suspend fun renumber(numberOf: (Long) -> Long) {
        dataStore.edit { prefs ->
            prefs[KEY]?.let { saved -> prefs[KEY] = saved.mapTo(HashSet()) { it.toLongOrNull()?.let(numberOf)?.toString() ?: it } }
        }
    }

    suspend fun addAll(
        songs: Collection<Long>,
        albums: Collection<Long>,
        playlists: Collection<Long>,
        artists: Collection<FavoriteArtist>,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY] = prefs[KEY].orEmpty() + songs.map(Long::toString)
            prefs[ALBUM_KEY] = prefs[ALBUM_KEY].orEmpty() + albums.map(Long::toString)
            prefs[PLAYLIST_KEY] = prefs[PLAYLIST_KEY].orEmpty() + playlists.map(Long::toString)
            val saved = prefs[ARTIST_KEY].orEmpty()
            val known = saved.mapTo(HashSet()) { decodeArtist(it).key }
            prefs[ARTIST_KEY] = saved + artists.filter { known.add(it.key) }.map(::encodeArtist)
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

    override fun observeFavoriteArtists(): Flow<List<FavoriteArtist>> =
        dataStore.data
            .map { prefs -> prefs[ARTIST_KEY].orEmpty() }
            .distinctUntilChanged()
            .map { saved -> saved.map(::decodeArtist).sortedBy { it.name.lowercase() } }

    override suspend fun setArtistsFavorite(artists: Collection<FavoriteArtist>, favorite: Boolean) {
        if (artists.isEmpty()) return
        val byKey = artists.associateBy(FavoriteArtist::key)
        dataStore.edit { prefs ->
            val others = prefs[ARTIST_KEY].orEmpty().filterTo(mutableSetOf()) { decodeArtist(it).key !in byKey }
            prefs[ARTIST_KEY] = if (favorite) others + byKey.values.map(::encodeArtist) else others
        }
    }

    private fun encodeArtist(artist: FavoriteArtist): String =
        artist.name.replace(ARTIST_SEPARATOR, ' ') + ARTIST_SEPARATOR + artist.imageUrl.orEmpty()

    private fun decodeArtist(saved: String) = FavoriteArtist(
        name = saved.substringBefore(ARTIST_SEPARATOR),
        imageUrl = saved.substringAfter(ARTIST_SEPARATOR, "").ifBlank { null },
    )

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
        val ARTIST_KEY = stringSetPreferencesKey("favorite_artists")
        const val ARTIST_SEPARATOR = '\n'
    }
}
