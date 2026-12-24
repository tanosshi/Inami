package com.tanos.inami.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tanos.inami.model.OnlineService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Remembers whose liked songs the user looked at last. */
@Singleton
class LikedSongsStore @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val lastService: Flow<OnlineService?> = dataStore.data
        .map { saved -> OnlineService.entries.firstOrNull { it.name == saved[LAST_SERVICE] } }
        .distinctUntilChanged()

    suspend fun opened(service: OnlineService) {
        dataStore.edit { it[LAST_SERVICE] = service.name }
    }

    private companion object {
        val LAST_SERVICE = stringPreferencesKey("liked_songs_last_service")
    }
}
