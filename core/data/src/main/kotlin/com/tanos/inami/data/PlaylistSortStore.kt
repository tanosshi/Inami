package com.tanos.inami.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.PlaylistSortField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Remembers how each playlist is sorted, by its local id or its online one. Playlists in their own order aren't kept. */
@Singleton
class PlaylistSortStore @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val sorts: Flow<Map<String, PlaylistSort>> = dataStore.data
        .map { it[SORTS].orEmpty() }
        .distinctUntilChanged()
        .map(::decode)

    suspend fun set(playlistKey: String, sort: PlaylistSort) {
        dataStore.edit { saved ->
            val others = saved[SORTS].orEmpty().filterNotTo(HashSet()) { it.substringAfterLast(SEPARATOR) == playlistKey }
            saved[SORTS] = if (sort.isPlaylistOrder) others else others + encode(playlistKey, sort)
        }
    }

    internal companion object {
        private val SORTS = stringSetPreferencesKey("playlist_sorts")
        private const val SEPARATOR = '|'

        fun encode(playlistKey: String, sort: PlaylistSort): String =
            listOf(sort.field.name, sort.descending, playlistKey).joinToString(SEPARATOR.toString())

        fun decode(saved: Set<String>): Map<String, PlaylistSort> = buildMap {
            saved.forEach { entry ->
                val (fieldName, descending, playlistKey) = entry.split(SEPARATOR).takeIf { it.size == 3 } ?: return@forEach
                val field = PlaylistSortField.entries.firstOrNull { it.name == fieldName } ?: return@forEach
                put(playlistKey, PlaylistSort(field, descending.toBoolean()))
            }
        }
    }
}
