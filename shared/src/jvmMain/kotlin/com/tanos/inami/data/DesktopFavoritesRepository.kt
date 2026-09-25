package com.tanos.inami.data

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.prefs.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * This PC's favourite songs, albums and playlists, in one JSON file in app data (I08). Changes are serialized,
 * so the UI and the Remote host's request threads never lose each other's updates, and there is no size cap
 * (Preferences values stop at 8 KB, around 1,000 favourites). The first run moves favourites over from the
 * old Preferences node and then removes them there.
 */
class DesktopFavoritesRepository(
    private val file: Path,
    legacy: Preferences? = null,
) : FavoritesRepository {
    @Serializable
    private data class Stored(
        val songs: Set<Long> = emptySet(),
        val albums: Set<Long> = emptySet(),
        val playlists: Set<Long> = emptySet(),
    )

    private val lock = Mutex()
    private val state = MutableStateFlow(load(legacy))

    override fun observeFavorites(): Flow<Set<Long>> = state.map { it.songs }.distinctUntilChanged()

    override suspend fun setFavorite(songId: Long, favorite: Boolean) =
        update { it.copy(songs = it.songs.toggled(songId, favorite)) }

    override suspend fun isFavorite(songId: Long): Boolean = songId in state.value.songs

    override fun observeFavoriteAlbums(): Flow<Set<Long>> = state.map { it.albums }.distinctUntilChanged()

    override suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean) =
        update { it.copy(albums = it.albums.toggled(albumId, favorite)) }

    override fun observeFavoritePlaylists(): Flow<Set<Long>> = state.map { it.playlists }.distinctUntilChanged()

    override suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) =
        update { it.copy(playlists = it.playlists.toggled(playlistId, favorite)) }

    /** Saved before it is shown, so a failed write never shows a favourite that would be lost. */
    private suspend fun update(change: (Stored) -> Stored) = withContext(Dispatchers.IO) {
        lock.withLock {
            val updated = change(state.value)
            if (updated == state.value) return@withLock
            save(updated)
            state.value = updated
        }
    }

    private fun Set<Long>.toggled(id: Long, enabled: Boolean) = if (enabled) this + id else this - id

    private fun save(stored: Stored) = AtomicFiles.write(file, json.encodeToString(Stored.serializer(), stored).encodeToByteArray())

    private fun load(legacy: Preferences?): Stored {
        if (Files.isRegularFile(file)) {
            return try {
                json.decodeFromString(Stored.serializer(), Files.readString(file))
            } catch (_: Exception) {
                // Keep the unreadable file for recovery instead of overwriting it on the next change.
                runCatching { Files.move(file, file.resolveSibling("${file.fileName}.bad"), StandardCopyOption.REPLACE_EXISTING) }
                Stored()
            }
        }
        legacy ?: return Stored()
        val migrated = Stored(legacy.readIds(SONGS_KEY), legacy.readIds(ALBUMS_KEY), legacy.readIds(PLAYLISTS_KEY))
        if (migrated != Stored()) save(migrated)
        runCatching {
            listOf(SONGS_KEY, ALBUMS_KEY, PLAYLISTS_KEY).forEach(legacy::remove)
            legacy.flush()
        }
        return migrated
    }

    private companion object {
        const val SONGS_KEY = "favoriteSongIds"
        const val ALBUMS_KEY = "favoriteAlbumIds"
        const val PLAYLISTS_KEY = "favoritePlaylistIds"
        val json = Json { ignoreUnknownKeys = true }
    }
}

private fun Preferences.readIds(key: String): Set<Long> =
    get(key, "").split(',').mapNotNull(String::toLongOrNull).toSet()
