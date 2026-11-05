package com.tanos.inami.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.LastFmImportMode
import com.tanos.inami.model.LastFmLibraryImport
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class LastFmImportStatus(
    val running: Boolean = false,
    val lastRunAtMs: Long? = null,
    val songCount: Int = 0,
    val queuedDownloads: Int = 0,
    /** Download mode is on but no music folder is chosen, so the songs are only streamed. */
    val needsDownloadFolder: Boolean = false,
    val failure: String? = null,
)

/**
 * Keeps a "From Last.fm" playlist of the songs played most on Last.fm in the chosen window that this device does not
 * have, streamed when played, and in download mode queues them into the music folder too. It runs when the settings
 * change and at most once a day otherwise, since the charts move slowly.
 */
@Singleton
class LastFmLibraryImporter @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val lastFmRepository: Provider<LastFmRepository>,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    @param:LocalBackend private val playlistRepository: Provider<PlaylistRepository>,
    private val downloadRepository: Provider<DownloadRepository>,
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val mutex = Mutex()
    private val _status = MutableStateFlow(LastFmImportStatus())
    val status: StateFlow<LastFmImportStatus> = _status.asStateFlow()

    @OptIn(FlowPreview::class)
    fun attach(scope: CoroutineScope) {
        _status.value = _status.value.copy(lastRunAtMs = prefs.getLong(KEY_LAST_RUN, 0L).takeIf { it > 0L })
        scope.launch(ioDispatcher) {
            combine(
                settingsRepository.observeSettings().map { settings ->
                    settings.lastFm.libraryImport.normalized().takeIf {
                        settings.networking.lastFmTrackingEnabled && !settings.networking.isOffline
                    }
                },
                lastFmRepository.get().observeProfile().map { it.isLoggedIn },
            ) { config, loggedIn -> config?.takeIf { loggedIn } }
                .distinctUntilChanged()
                .debounce(SETTLE_MS)
                .collect { config ->
                    when {
                        config == null -> Unit
                        !config.enabled -> removePlaylist()
                        configKey(config) != prefs.getString(KEY_CONFIG, null) || isDue() -> sync(config)
                    }
                }
        }
    }

    /** Asked for from settings: runs now whatever the daily schedule says. */
    fun syncNow(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            val config = settingsRepository.observeSettings().first().lastFm.libraryImport.normalized()
            if (config.enabled) sync(config)
        }
    }

    private suspend fun sync(config: LastFmLibraryImport) = mutex.withLock {
        _status.value = _status.value.copy(running = true, failure = null)
        try {
            val picks = pick(config)
            val tracks = resolve(picks)
            val playlistId = ensurePlaylist()
            playlistRepository.get().clearResolvedOnlineTracks(playlistId)
            if (tracks.isNotEmpty()) playlistRepository.get().addResolvedOnlineTracks(playlistId, tracks)
            var queued = 0
            var needsFolder = false
            if (config.mode == LastFmImportMode.DOWNLOAD) {
                val settings = settingsRepository.observeSettings().first()
                val folder = settings.downloadTreeUri?.takeIf(String::isNotBlank)
                if (folder == null) {
                    needsFolder = tracks.isNotEmpty()
                } else {
                    val already = prefs.getStringSet(KEY_DOWNLOADED, emptySet()).orEmpty()
                    val fresh = tracks.filter { it.sourceId !in already }
                    fresh.forEach { track ->
                        runCatching { downloadRepository.get().enqueue(DownloadRequest(track, settings.defaultDownloadFormat, folder)) }
                            .onSuccess { queued++ }
                    }
                    prefs.edit { putStringSet(KEY_DOWNLOADED, already + fresh.map(RemoteTrack::sourceId)) }
                }
            }
            val now = System.currentTimeMillis()
            prefs.edit {
                putLong(KEY_LAST_RUN, now)
                putString(KEY_CONFIG, configKey(config))
            }
            _status.value = LastFmImportStatus(
                lastRunAtMs = now,
                songCount = tracks.size,
                queuedDownloads = queued,
                needsDownloadFolder = needsFolder,
            )
        } catch (cancelled: CancellationException) {
            _status.value = _status.value.copy(running = false)
            throw cancelled
        } catch (error: Exception) {
            _status.value = _status.value.copy(running = false, failure = error.message ?: "Couldn't reach Last.fm")
        }
    }

    /**
     * The window's chart without excluded artists or genres and without songs already in the library. As many as
     * were played at least a few times, never fewer than the minimum nor more than the maximum.
     */
    private suspend fun pick(config: LastFmLibraryImport): List<LastFmTrackPlayCount> {
        val lastFm = lastFmRepository.get()
        val chart = lastFm.topTracks(config.period.lastFmPeriod, config.maxSongs * CHART_HEADROOM)
        val excludedArtists = config.excludedArtists.mapNotNullTo(HashSet(), LastFmTrackIdentity::primaryArtistKey)
        val excludedGenres = config.excludedGenres.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
        val candidates = ArrayList<LastFmTrackPlayCount>()
        for (track in chart) {
            if (excludedGenres.isEmpty() && candidates.size >= config.maxSongs) break
            val artistKey = LastFmTrackIdentity.primaryArtistKey(track.artist)
            if (artistKey != null && artistKey in excludedArtists) continue
            if (inLibrary(track)) continue
            candidates += track
        }
        val kept = if (excludedGenres.isEmpty()) {
            candidates
        } else {
            val genres = artistGenres(lastFm, candidates.mapTo(LinkedHashSet(), LastFmTrackPlayCount::artist))
            candidates.filterNot { track -> genres[track.artist].orEmpty().any(excludedGenres::contains) }.take(config.maxSongs)
        }
        val wanted = kept.count { it.playCount >= MIN_PLAYS }.coerceIn(config.minSongs, config.maxSongs)
        return kept.take(wanted)
    }

    private suspend fun artistGenres(lastFm: LastFmRepository, artists: Collection<String>): Map<String, Set<String>> =
        coroutineScope {
            val permits = Semaphore(TAG_LOOKUP_PARALLELISM)
            artists.map { artist ->
                async {
                    val tags = try {
                        permits.withPermit { lastFm.artistTags(artist) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                    artist to tags.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
                }
            }.awaitAll().toMap()
        }

    private suspend fun inLibrary(track: LastFmTrackPlayCount): Boolean {
        val hits = runCatching { musicRepository.search(TrackMatching.scrobbleTitle(track.name)).first() }.getOrDefault(emptyList())
        return hits.any { song ->
            (TrackMatching.score(track.name, track.artist, 0L, song.title, song.artist, song.durationMs) ?: 0f) >= LIBRARY_MATCH
        }
    }

    private suspend fun resolve(picks: List<LastFmTrackPlayCount>): List<RemoteTrack> = picks.mapNotNull { track ->
        streamingRepository.findRecording(
            title = track.name,
            artist = track.artist,
            durationMs = 0L,
            queries = listOf("${track.artist} ${track.name}", "${track.artist} ${track.name} official audio"),
        )?.copy(title = track.name, artist = track.artist)
    }.distinctBy(RemoteTrack::sourceId)

    private suspend fun ensurePlaylist(): Long = withContext(ioDispatcher) {
        val repository = playlistRepository.get()
        val stored = prefs.getLong(KEY_PLAYLIST, -1L)
        if (stored > 0L && repository.observePlaylist(stored).firstOrNull() != null) return@withContext stored
        repository.createPlaylist(PLAYLIST_NAME).also { id -> prefs.edit { putLong(KEY_PLAYLIST, id) } }
    }

    private suspend fun removePlaylist() = mutex.withLock {
        val stored = prefs.getLong(KEY_PLAYLIST, -1L)
        if (stored <= 0L) return@withLock
        runCatching {
            val repository = playlistRepository.get()
            repository.clearResolvedOnlineTracks(stored)
            repository.observePlaylist(stored).firstOrNull()?.let { repository.deletePlaylist(it.id) }
        }
        prefs.edit { remove(KEY_PLAYLIST).remove(KEY_CONFIG) }
        _status.value = LastFmImportStatus(lastRunAtMs = _status.value.lastRunAtMs)
    }

    private fun isDue(): Boolean = System.currentTimeMillis() - prefs.getLong(KEY_LAST_RUN, 0L) > DAY_MS

    private fun configKey(config: LastFmLibraryImport): String = config.copy(enabled = true).toString()

    private companion object {
        const val PREFS_NAME = "lastfm_library_import"
        const val KEY_LAST_RUN = "last_run"
        const val KEY_CONFIG = "config"
        const val KEY_PLAYLIST = "playlist_id"
        const val KEY_DOWNLOADED = "downloaded"
        const val PLAYLIST_NAME = "From Last.fm"
        const val SETTLE_MS = 2_000L
        const val DAY_MS = 24 * 60 * 60 * 1_000L
        const val CHART_HEADROOM = 3
        const val MIN_PLAYS = 3
        const val LIBRARY_MATCH = 0.75f
        const val TAG_LOOKUP_PARALLELISM = 4
    }
}
