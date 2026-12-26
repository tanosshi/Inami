package com.tanos.inami.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tanos.inami.model.PlaylistShelf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistShelfStore @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val shelf: Flow<PlaylistShelf> = dataStore.data
        .map { it[PINS].orEmpty() to it[PLAYS].orEmpty() }
        .distinctUntilChanged()
        .map { (pins, plays) -> PlaylistShelf(decodePins(pins), decodePlays(plays)) }

    /** [keys] are all names of one playlist; the first one is kept. */
    suspend fun setPinned(keys: List<String>, pinned: Boolean) {
        dataStore.edit { saved ->
            val others = decodePins(saved[PINS].orEmpty()) - keys.toSet()
            saved.put(PINS, if (pinned) others + keys.take(1) else others)
        }
    }

    suspend fun recordPlay(key: String, atSec: Long) {
        dataStore.edit { saved ->
            val plays = decodePlays(saved[PLAYS].orEmpty()) + (key to atSec)
            saved.putPlays(plays)
        }
    }

    suspend fun forget(key: String) {
        dataStore.edit { saved ->
            saved.put(PINS, decodePins(saved[PINS].orEmpty()) - key)
            saved.putPlays(decodePlays(saved[PLAYS].orEmpty()) - key)
        }
    }

    private fun MutablePreferences.putPlays(plays: Map<String, Long>) = put(
        PLAYS,
        plays.entries.sortedByDescending { it.value }.take(MAX_PLAYS).map { "${it.value}$SEPARATOR${it.key}" },
    )

    private fun MutablePreferences.put(key: Preferences.Key<String>, lines: List<String>) {
        if (lines.isEmpty()) remove(key) else set(key, lines.joinToString("\n"))
    }

    internal companion object {
        private val PINS = stringPreferencesKey("playlist_pins")
        private val PLAYS = stringPreferencesKey("playlist_last_plays")
        private const val SEPARATOR = '|'
        const val MAX_PLAYS = 500

        fun decodePins(saved: String): List<String> = saved.lines().filter(String::isNotBlank).distinct()

        fun decodePlays(saved: String): Map<String, Long> = buildMap {
            saved.lineSequence().forEach { line ->
                val atSec = line.substringBefore(SEPARATOR, "").toLongOrNull() ?: return@forEach
                put(line.substringAfter(SEPARATOR), atSec)
            }
        }
    }
}
