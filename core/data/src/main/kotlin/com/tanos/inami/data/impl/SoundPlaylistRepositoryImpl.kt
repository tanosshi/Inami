package com.tanos.inami.data.impl

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoundPlaylistRepository
import com.tanos.inami.data.SoundPlaylistSummary
import com.tanos.inami.data.SoundPlaylistsStatus
import com.tanos.inami.data.analysis.SoundEnergyRepository
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.internal.AutoPlaylistWriter
import com.tanos.inami.data.internal.SoundPlaylistPicker
import com.tanos.inami.data.internal.SoundPlaylistPicker.Pick
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.GenreRules
import com.tanos.inami.model.SOUND_PLAYLIST_LIMIT_RANGE
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoundPlaylistRepositoryImpl @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val soundEnergy: SoundEnergyRepository,
    private val playlistDao: PlaylistDao,
    private val smartShuffleDao: SmartShuffleDao,
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SoundPlaylistRepository {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val writer by lazy { AutoPlaylistWriter(prefs, playlistDao) }
    private val status = MutableStateFlow(SoundPlaylistsStatus())
    private val writeMutex = Mutex()
    private var pending: Job? = null

    init {
        appScope.launch(ioDispatcher) {
            status.value = storedStatus()
            settingsRepository.observeSettings()
                .map { it.listeningHabits.let { habits -> habits.soundPlaylists to habits.maxSoundPlaylists } }
                .distinctUntilChanged()
                .collectIndexed { index, (enabled, limit) ->
                    // Starting up with nothing changed keeps the stored playlists; the audio index refreshes them itself.
                    val upToDate = index == 0 && enabled && status.value.playlists.isNotEmpty() &&
                        prefs.getInt(KEY_LIMIT, 0) == limit && prefs.getInt(KEY_STYLES, 0) == STYLES_VERSION
                    if (!upToDate) refreshInBackground()
                }
        }
    }

    override fun observePlaylists(): Flow<SoundPlaylistsStatus> = status.asStateFlow()

    override suspend fun setEnabled(enabled: Boolean) {
        if (enabled) status.update { it.copy(refreshing = true) }
        settingsRepository.updateListeningHabits { it.copy(soundPlaylists = enabled) }
    }

    override suspend fun setLimit(limit: Int) {
        val clamped = limit.coerceIn(SOUND_PLAYLIST_LIMIT_RANGE)
        status.update { it.copy(refreshing = true) }
        settingsRepository.updateListeningHabits { it.copy(soundPlaylistCount = clamped) }
    }

    override fun refreshInBackground() {
        synchronized(this) {
            pending?.cancel()
            pending = appScope.launch(ioDispatcher) { refresh() }
        }
    }

    private suspend fun refresh() {
        val habits = settingsRepository.observeSettings().first().listeningHabits
        if (!habits.soundPlaylists) {
            withContext(NonCancellable) { writeMutex.withLock { removeAll() } }
            status.value = SoundPlaylistsStatus()
            return
        }
        status.update { it.copy(refreshing = true) }
        try {
            soundEnergy.invalidate()
            val snapshot = soundEnergy.snapshot()
            val excluded = habits.autoPlaylistExcludedArtists.mapNotNullTo(HashSet(), LastFmTrackIdentity::primaryArtistKey)
            val excludedGenres = habits.autoPlaylistExcludedGenres.mapTo(HashSet(), ::genreKey)
            val tags = smartShuffleDao.librarySignalTags().groupBy { it.songId }
            val canonicalGenres = HashMap<String, String?>()
            val songs = snapshot.signalsBySongId.values.mapNotNull { row ->
                val energy = snapshot.energyOf(row.songId) ?: return@mapNotNull null
                // Untagged songs share no artist, so they are never capped together as if they did.
                val artistKey = row.artist.takeUnless(::isUnknownArtist)?.let(LastFmTrackIdentity::primaryArtistKey)
                val artistExcluded = excluded.isNotEmpty() &&
                    ArtistCredit.split(row.artist).any { LastFmTrackIdentity.primaryArtistKey(it) in excluded }
                val rows = tags[row.songId].orEmpty()
                val genres = rows.flatMap { it.genre?.split(GENRE_SEPARATORS).orEmpty() }
                if (artistExcluded || genres.any { genreKey(it) in excludedGenres }) return@mapNotNull null
                SoundPlaylistPicker.Song(
                    signals = row,
                    energy = energy,
                    artistKey = artistKey,
                    genres = genres.mapNotNull { canonicalGenres.getOrPut(it) { GenreRules.canonical(it) } },
                    year = rows.firstOrNull()?.year,
                )
            }
            val limit = habits.maxSoundPlaylists
            withContext(NonCancellable) {
                writeMutex.withLock {
                    rememberDeleted()
                    val picks = SoundPlaylistPicker.pick(songs, limit, existing = storedKeys(ID), blocked = storedKeys(DELETED))
                    write(picks, limitLowered = limit < prefs.getInt(KEY_LIMIT, 0))
                    prefs.edit {
                        putInt(KEY_LIMIT, limit)
                        putInt(KEY_STYLES, STYLES_VERSION)
                    }
                }
            }
            status.value = SoundPlaylistsStatus(
                playlists = storedStatus().playlists,
                analysedSongs = snapshot.scale.songCount,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status.update { it.copy(refreshing = false) }
        }
    }

    /** A playlist the user deleted stays away until sound playlists are switched off and on again. */
    private suspend fun rememberDeleted() = storedKeys(ID).forEach { key ->
        if (playlistDao.observePlaylist(prefs.getLong(key + ID, 0L)).firstOrNull() == null) {
            forget(key)
            prefs.edit { putBoolean(key + DELETED, true) }
        }
    }

    /** A list that no longer stands out goes away, unless the user edited it; asking for fewer lists drops those too. */
    private suspend fun write(picks: List<Pick>, limitLowered: Boolean) {
        val chosen = picks.mapTo(HashSet()) { it.key }
        storedKeys(ID).filter { it !in chosen }.forEach { key ->
            if (limitLowered) remove(key) else sync(key, nameOf(key), emptyList())
        }
        picks.forEachIndexed { rank, pick ->
            val unchanged = prefs.contains(pick.key + ID) && prefs.getInt(pick.key + SIGNATURE, 0) == pick.songIds.hashCode()
            if (!unchanged) sync(pick.key, pick.name, pick.songIds)
            if (prefs.contains(pick.key + ID)) prefs.edit { putInt(pick.key + RANK, rank) }
        }
    }

    private suspend fun sync(key: String, name: String, songIds: List<Long>) {
        val synced = writer.sync(
            key = key,
            playlistId = prefs.getLong(key + ID, 0L).takeIf { it > 0L },
            name = name,
            limit = SoundPlaylistPicker.MAX_SONGS,
            stored = AutoPlaylistWriter.Stored(songCount = prefs.getInt(key + COUNT, 0), updatedAtMs = null),
        ) { removed -> songIds.filter { it !in removed } }
        val playlistId = synced.playlistId ?: return forget(key)
        prefs.edit {
            putLong(key + ID, playlistId)
            putString(key + NAME, name)
            putInt(key + COUNT, synced.songIds.size)
            putInt(key + SIGNATURE, songIds.hashCode())
        }
    }

    private suspend fun removeAll() {
        storedKeys(ID).forEach { remove(it) }
        prefs.edit { storedKeys(DELETED).forEach { remove(it + DELETED) } }
    }

    private suspend fun remove(key: String) {
        playlistDao.observePlaylist(prefs.getLong(key + ID, 0L)).firstOrNull()?.let { playlistDao.deletePlaylist(it) }
        forget(key)
    }

    private fun forget(key: String) {
        writer.forget(key)
        prefs.edit { listOf(ID, NAME, COUNT, SIGNATURE, RANK).forEach { remove(key + it) } }
    }

    private fun storedStatus(): SoundPlaylistsStatus = SoundPlaylistsStatus(
        playlists = storedKeys(ID)
            .sortedBy { prefs.getInt(it + RANK, Int.MAX_VALUE) }
            .map { SoundPlaylistSummary(prefs.getLong(it + ID, 0L), nameOf(it), prefs.getInt(it + COUNT, 0)) },
        analysedSongs = status.value.analysedSongs,
    )

    private fun storedKeys(suffix: String): Set<String> =
        prefs.all.keys.filter { it.endsWith(suffix) }.mapTo(LinkedHashSet()) { it.removeSuffix(suffix) }

    /** Lists made before names were stored are all plain styles, whose name is their key in words. */
    private fun nameOf(key: String): String = prefs.getString(key + NAME, null)
        ?: if (key == "BRIGHT") "Bright and airy" else key.lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar(Char::uppercase)

    private fun genreKey(genre: String): String = genre.trim().lowercase(Locale.ROOT)

    private fun isUnknownArtist(artist: String) =
        artist.isBlank() || artist == "<unknown>" || artist.equals("Unknown Artist", ignoreCase = true)

    private companion object {
        const val PREFS_NAME = "sound_playlists"
        const val KEY_LIMIT = "limit"
        const val KEY_STYLES = "styles_version"

        /** Raise when styles are added, so the lists are cut again once after the update. */
        const val STYLES_VERSION = 2

        const val ID = "_id"
        const val NAME = "_name"
        const val COUNT = "_count"
        const val SIGNATURE = "_signature"
        const val RANK = "_rank"
        const val DELETED = "_deleted"
        val GENRE_SEPARATORS = Regex("[;,/]")
    }
}
