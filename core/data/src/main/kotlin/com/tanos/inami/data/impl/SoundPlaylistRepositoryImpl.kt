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
import com.tanos.inami.data.internal.SoundPlaylistKind
import com.tanos.inami.data.internal.SoundPlaylistPicker
import com.tanos.inami.data.internal.SoundPlaylistPicker.Pick
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.model.ArtistCredit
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
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoundPlaylistRepositoryImpl @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val soundEnergy: SoundEnergyRepository,
    private val playlistDao: PlaylistDao,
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
                .map { it.listeningHabits.let { habits -> habits.soundPlaylists to habits.soundPlaylistLimit } }
                .distinctUntilChanged()
                .collectIndexed { index, (enabled, limit) ->
                    // Starting up with nothing changed keeps the stored playlists; the audio index refreshes them itself.
                    val upToDate = index == 0 && enabled && status.value.playlists.isNotEmpty() &&
                        prefs.getInt(KEY_LIMIT, 0) == limit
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
        settingsRepository.updateListeningHabits { it.copy(soundPlaylistLimit = clamped) }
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
            val songs = snapshot.signalsBySongId.values.mapNotNull { row ->
                val energy = snapshot.energyOf(row.songId) ?: return@mapNotNull null
                // Untagged songs share no artist, so they are never capped together as if they did.
                val artistKey = row.artist.takeUnless(::isUnknownArtist)?.let(LastFmTrackIdentity::primaryArtistKey)
                val artistExcluded = excluded.isNotEmpty() &&
                    ArtistCredit.split(row.artist).any { LastFmTrackIdentity.primaryArtistKey(it) in excluded }
                if (artistExcluded) null else SoundPlaylistPicker.Song(row, energy, artistKey)
            }
            val picks = SoundPlaylistPicker.pick(songs, habits.soundPlaylistLimit.coerceIn(SOUND_PLAYLIST_LIMIT_RANGE))
            withContext(NonCancellable) {
                writeMutex.withLock {
                    write(picks, limitLowered = habits.soundPlaylistLimit < prefs.getInt(KEY_LIMIT, 0))
                    prefs.edit { putInt(KEY_LIMIT, habits.soundPlaylistLimit) }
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
    private suspend fun rememberDeleted() = SoundPlaylistKind.entries.forEach { kind ->
        val id = prefs.getLong(keyId(kind), 0L).takeIf { it > 0L } ?: return@forEach
        if (playlistDao.observePlaylist(id).firstOrNull() == null) {
            remove(kind)
            prefs.edit { putBoolean(keyDeleted(kind), true) }
        }
    }

    /** A list that no longer stands out goes away, unless the user edited it; asking for fewer lists drops those too. */
    private suspend fun write(picks: List<Pick>, limitLowered: Boolean) {
        rememberDeleted()
        val chosen = picks.associateBy { it.kind }
        SoundPlaylistKind.entries.filter { it !in chosen }.forEach { kind ->
            if (limitLowered) remove(kind) else if (prefs.contains(keyId(kind))) sync(kind, emptyList())
        }
        picks.forEach { pick ->
            if (prefs.getBoolean(keyDeleted(pick.kind), false)) return@forEach
            val existing = prefs.getLong(keyId(pick.kind), 0L).takeIf { it > 0L }
                ?.let { playlistDao.observePlaylist(it).firstOrNull() }
            val signature = pick.songIds.hashCode()
            if (existing != null && prefs.getInt(keySignature(pick.kind), 0) == signature) return@forEach
            sync(pick.kind, pick.songIds)
        }
        picks.forEachIndexed { rank, pick -> prefs.edit { putInt(keyRank(pick.kind), rank) } }
    }

    private suspend fun sync(kind: SoundPlaylistKind, songIds: List<Long>) {
        val synced = writer.sync(
            key = kind.name,
            playlistId = prefs.getLong(keyId(kind), 0L).takeIf { it > 0L },
            name = kind.playlistName,
            limit = SoundPlaylistPicker.MAX_SONGS,
            stored = AutoPlaylistWriter.Stored(songCount = prefs.getInt(keyCount(kind), 0), updatedAtMs = null),
        ) { removed -> songIds.filter { it !in removed } }
        val playlistId = synced.playlistId ?: return forget(kind)
        prefs.edit {
            putLong(keyId(kind), playlistId)
            putInt(keyCount(kind), synced.songIds.size)
            putInt(keySignature(kind), songIds.hashCode())
        }
    }

    private suspend fun removeAll() = SoundPlaylistKind.entries.forEach { kind ->
        remove(kind)
        prefs.edit { remove(keyDeleted(kind)) }
    }

    private suspend fun remove(kind: SoundPlaylistKind) {
        val id = prefs.getLong(keyId(kind), 0L).takeIf { it > 0L } ?: return
        playlistDao.observePlaylist(id).firstOrNull()?.let { playlistDao.deletePlaylist(it) }
        forget(kind)
    }

    private fun forget(kind: SoundPlaylistKind) {
        writer.forget(kind.name)
        prefs.edit {
            remove(keyId(kind))
            remove(keyCount(kind))
            remove(keySignature(kind))
            remove(keyRank(kind))
        }
    }

    private fun storedStatus(): SoundPlaylistsStatus = SoundPlaylistsStatus(
        playlists = SoundPlaylistKind.entries
            .mapNotNull { kind ->
                val id = prefs.getLong(keyId(kind), 0L).takeIf { it > 0L } ?: return@mapNotNull null
                prefs.getInt(keyRank(kind), kind.ordinal) to
                    SoundPlaylistSummary(id, kind.playlistName, prefs.getInt(keyCount(kind), 0))
            }
            .sortedBy { it.first }
            .map { it.second },
        analysedSongs = status.value.analysedSongs,
    )

    private fun isUnknownArtist(artist: String) =
        artist.isBlank() || artist == "<unknown>" || artist.equals("Unknown Artist", ignoreCase = true)

    private fun keyId(kind: SoundPlaylistKind) = "${kind.name}_id"
    private fun keyCount(kind: SoundPlaylistKind) = "${kind.name}_count"
    private fun keySignature(kind: SoundPlaylistKind) = "${kind.name}_signature"
    private fun keyRank(kind: SoundPlaylistKind) = "${kind.name}_rank"

    private fun keyDeleted(kind: SoundPlaylistKind) = "${kind.name}_deleted"

    private companion object {
        const val KEY_LIMIT = "limit"
        const val PREFS_NAME = "sound_playlists"
    }
}
