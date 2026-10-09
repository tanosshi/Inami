package com.tanos.inami.data.history

import android.content.Context
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.database.LastFmSongLinkEntity
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.model.LastFmSurface
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class LastFmSongLinker @Inject constructor(
    private val dao: ListeningHabitsDao,
    private val aggregator: LastFmHistoryAggregator,
    private val sessionStore: LastFmSessionStore,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationContext private val context: Context,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val mutex = Mutex()

    suspend fun refresh(force: Boolean = false) = withContext(ioDispatcher) {
        mutex.withLock {
            val username = activeAccount()
            if (username == null) {
                if (prefs.getString(KEY_SIGNATURE, null) != null || force) {
                    dao.clearLinks()
                    prefs.edit { remove(KEY_SIGNATURE) }
                }
                return@withLock
            }
            try {
                aggregator.applyPending(username)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
            val signature = listOf(
                username.lowercase(),
                dao.songCount(),
                dao.maxSongId(),
                dao.aggregateCount(username),
                LastFmHistoryAggregator.AGGREGATE_VERSION,
            ).joinToString("|")
            if (!force && prefs.getString(KEY_SIGNATURE, null) == signature) return@withLock

            val songsByKey = HashMap<String, MutableList<Long>>()
            dao.songIdentities().forEach { song ->
                if (song.title.isBlank() || song.artist.isBlank()) return@forEach
                songsByKey.getOrPut(LastFmTrackIdentity.trackKey(null, song.artist, song.title)) { ArrayList(1) } += song.id
            }
            val links = ArrayList<LastFmSongLinkEntity>()
            dao.trackIdentities(username).forEach { track ->
                val textKey = LastFmTrackIdentity.trackKey(null, track.displayArtist, track.displayTitle)
                songsByKey[textKey]?.forEach { songId -> links += LastFmSongLinkEntity(username, track.trackKey, songId) }
            }
            dao.replaceLinks(links)
            prefs.edit { putString(KEY_SIGNATURE, signature) }
        }
    }

    suspend fun activeAccount(): String? {
        val settings = settingsRepository.observeSettings().first()
        if (!settings.networking.lastFmTrackingEnabled || !settings.lastFm.shows(LastFmSurface.LISTENING_HABITS)) {
            return null
        }
        return sessionStore.profile.value?.username?.takeIf(String::isNotBlank)
    }

    private companion object {
        const val PREFS_NAME = "lastfm_song_links"
        const val KEY_SIGNATURE = "signature"
    }
}
