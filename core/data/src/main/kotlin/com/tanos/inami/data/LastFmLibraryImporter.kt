package com.tanos.inami.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.scan.RawScanItem
import com.tanos.inami.data.work.LastFmLibraryImportWorker
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.model.onlineTrackKey
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.LastFmImportMode
import com.tanos.inami.model.LastFmLibraryImport
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

data class LastFmImportStatus(
    val running: Boolean = false,
    val lastRunAtMs: Long? = null,
    val songCount: Int = 0,
    val queuedDownloads: Int = 0,
    /** Download mode is on but no music folder is chosen, so the songs are only streamed. */
    val needsDownloadFolder: Boolean = false,
    val failure: String? = null,
    /** An update was asked for and waits for the background worker (and a connection) to start. */
    val waiting: Boolean = false,
    val stage: LastFmImportStage = LastFmImportStage.FINDING,
    val checked: Int = 0,
    val total: Int = 0,
)

enum class LastFmImportStage {
    FINDING,
    DETAILS,
}

/**
 * Adds the songs played most on Last.fm in the chosen window that this device does not have to the library as online
 * songs ([LibraryStreams]): they sit in Tracks, Artists, Albums and Genres and stream when played. In download mode
 * they are queued into the music folder too, and the downloaded file takes the online row's place. Songs that leave
 * the chart leave the library unless the user put them in a playlist. It runs when the settings change and at most
 * once a day otherwise, since the charts move slowly.
 */
@Singleton
class LastFmLibraryImporter @Inject internal constructor(
    private val settingsRepository: SettingsRepository,
    private val lastFmRepository: Provider<LastFmRepository>,
    private val lastFmAccess: Provider<LastFmAccessRepository>,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    @param:LocalBackend private val playlistRepository: Provider<PlaylistRepository>,
    private val downloadRepository: Provider<DownloadRepository>,
    private val downloadFolder: Provider<DownloadFolderAccess>,
    private val indexer: LibraryIndexer,
    private val metadataRepository: Provider<MetadataRepository>,
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val mutex = Mutex()
    private val _status = MutableStateFlow(LastFmImportStatus())

    @Volatile
    private var runningKey: String? = null
    val status: StateFlow<LastFmImportStatus> = _status.asStateFlow()

    enum class Outcome { DONE, FAILED }

    @OptIn(FlowPreview::class)
    fun attach(scope: CoroutineScope) {
        _status.value = _status.value.copy(
            lastRunAtMs = prefs.getLong(KEY_LAST_RUN, 0L).takeIf { it > 0L },
            songCount = prefs.getInt(KEY_SONG_COUNT, 0),
        )
        scope.launch(ioDispatcher) {
            val waits = settingsRepository.observeSettings().map { it.networking.holdsBack(SaverTopic.SYNC) }
            combine(activeConfig(), waits, ::Pair)
                .distinctUntilChanged()
                .debounce(SETTLE_MS)
                .collect { (config, waits) ->
                    when {
                        config == null -> Unit
                        !config.enabled -> {
                            LastFmLibraryImportWorker.cancel(context)
                            removeAll()
                        }
                        // Restarting a running sync threw its progress away.
                        configKey(config) == runningKey -> Unit
                        configKey(config) != prefs.getString(KEY_CONFIG, null) ->
                            LastFmLibraryImportWorker.enqueue(context, force = false, replace = true)
                        isDue() && !waits -> LastFmLibraryImportWorker.enqueue(context, force = false, replace = false)
                    }
                }
        }
        // A finished download lands as a device file; its online row then steps aside.
        scope.launch(ioDispatcher) {
            indexer.scanState
                .filterIsInstance<ScanState.Done>()
                .filter { it.added > 0 }
                .debounce(SETTLE_MS)
                .collect { mutex.withLock { swapDownloaded() } }
        }
    }

    /** Asked for from settings: runs now in the background whatever the daily schedule says. */
    fun syncNow() {
        if (runningKey != null) return
        _status.update { it.copy(waiting = true, failure = null) }
        LastFmLibraryImportWorker.enqueue(context, force = true, replace = true)
    }

    /** Called by [LastFmLibraryImportWorker]; skips when nothing changed and the daily run isn't due, unless [force]. */
    internal suspend fun runSync(force: Boolean): Outcome {
        val config = activeConfig().first()
        if (config == null || !config.enabled ||
            (!force && configKey(config) == prefs.getString(KEY_CONFIG, null) && !isDue())
        ) {
            _status.update { it.copy(waiting = false) }
            return Outcome.DONE
        }
        return sync(config)
    }

    private fun activeConfig(): Flow<LastFmLibraryImport?> = combine(
        settingsRepository.observeSettings().map { settings ->
            settings.lastFm.libraryImport.normalized().takeIf {
                settings.networking.lastFmTrackingEnabled && !settings.networking.isOffline
            }
        },
        lastFmRepository.get().observeProfile().map { it.isLoggedIn },
    ) { config, loggedIn -> config?.takeIf { loggedIn } }

    private suspend fun sync(config: LastFmLibraryImport): Outcome = mutex.withLock {
        runningKey = configKey(config)
        _status.update { it.copy(running = true, waiting = false, failure = null, checked = 0, total = 0) }
        try {
            val added = addToLibrary(pick(config))
            val tracks = added.map(LibraryPick::track)
            val picked = added.mapTo(HashSet(), LibraryPick::id)
            indexer.removeStreams(
                ids = indexer.streamRows().filter { !it.isDeleted && it.id !in picked }.map { it.id },
                keepPlaylisted = true,
            )
            swapDownloaded()
            removeLegacyPlaylist()
            enrich(picked)
            var queued = 0
            var needsFolder = false
            if (config.mode == LastFmImportMode.DOWNLOAD) {
                val settings = settingsRepository.observeSettings().first()
                val folder = downloadFolder.get().usableFolder(settings.downloadTreeUri)
                if (folder == null) {
                    needsFolder = tracks.isNotEmpty()
                } else {
                    val already = prefs.getStringSet(KEY_DOWNLOADED, emptySet()).orEmpty()
                    val fresh = tracks.filter { it.sourceUrl !in already }
                    val started = fresh.filter { track ->
                        runCatching { downloadRepository.get().enqueue(DownloadRequest(track, settings.defaultDownloadFormat, folder)) }
                            .isSuccess
                    }
                    queued = started.size
                    // Only what really started counts as downloaded, so the next import tries the rest again.
                    prefs.edit { putStringSet(KEY_DOWNLOADED, already + started.map(RemoteTrack::sourceUrl)) }
                }
            }
            val now = System.currentTimeMillis()
            prefs.edit {
                putLong(KEY_LAST_RUN, now)
                putString(KEY_CONFIG, configKey(config))
                putInt(KEY_SONG_COUNT, tracks.size)
                putInt(KEY_PICKER_VERSION, PICKER_VERSION)
                remove(KEY_REPICKED)
            }
            _status.value = LastFmImportStatus(
                lastRunAtMs = now,
                songCount = tracks.size,
                queuedDownloads = queued,
                needsDownloadFolder = needsFolder,
            )
            Outcome.DONE
        } catch (cancelled: CancellationException) {
            _status.update { it.copy(running = false, waiting = false) }
            throw cancelled
        } catch (noChart: NoChartException) {
            _status.update { it.copy(running = false, waiting = false, failure = noChart.message) }
            if (noChart.refused) Outcome.DONE else Outcome.FAILED
        } catch (error: Exception) {
            _status.update { it.copy(running = false, waiting = false, failure = error.message ?: "Couldn't reach Last.fm") }
            Outcome.FAILED
        } finally {
            runningKey = null
        }
    }

    /**
     * The window's chart without excluded artists or genres and without songs already on the device. As many as
     * were played at least a few times, never fewer than the minimum nor more than the maximum.
     */
    private suspend fun pick(config: LastFmLibraryImport): List<LastFmTrackPlayCount> {
        val lastFm = lastFmRepository.get()
        val chart = lastFm.topTracks(config.period.lastFmPeriod, config.maxSongs * CHART_HEADROOM)
        if (chart.isEmpty()) throw NoChartException(refused = lastFmAccess.get().changes.first().scrobblesOnly)
        val excludedArtists = config.excludedArtists.mapNotNullTo(HashSet(), LastFmTrackIdentity::primaryArtistKey)
        val excludedGenres = config.excludedGenres.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
        val candidates = ArrayList<LastFmTrackPlayCount>()
        for (track in chart) {
            if (excludedGenres.isEmpty() && candidates.size >= config.maxSongs) break
            val artistKey = LastFmTrackIdentity.primaryArtistKey(track.artist)
            if (artistKey != null && artistKey in excludedArtists) continue
            if (deviceCopyOf(track.name, track.artist) != null) continue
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

    /** The library song that is a file on this device for this title and artist; online rows don't count. */
    private suspend fun deviceCopyOf(title: String, artist: String): Song? {
        val hits = runCatching { musicRepository.search(TrackMatching.scrobbleTitle(title)).first() }.getOrDefault(emptyList())
        return hits.firstOrNull { song ->
            song.source == SongSource.LOCAL &&
                (TrackMatching.score(title, artist, 0L, song.title, song.artist, song.durationMs) ?: 0f) >= LIBRARY_MATCH
        }
    }

    /** Enriches new songs a few at a time; comments wait until a song is opened (they took minutes here). */
    private suspend fun enrich(songIds: Collection<Long>) {
        val repository = metadataRepository.get()
        val pending = songIds.filterNot { repository.isEnriched(it) }
        if (pending.isEmpty()) return
        val options = settingsRepository.observeSettings().first().metadataEnricherOptions
            .ifEmpty { MetadataEnricherOption.entries.toSet() }
            .filterNotTo(HashSet()) { it.name.startsWith(COMMENTS_PREFIX) }
        _status.update { it.copy(stage = LastFmImportStage.DETAILS, checked = 0, total = pending.size) }
        val rows = indexer.songsByIds(pending)
        val permits = Semaphore(ENRICH_PARALLELISM)
        coroutineScope {
            rows.map { row -> async { permits.withPermit { enrichOne(repository, row, options) } } }.awaitAll()
        }
    }

    private suspend fun enrichOne(repository: MetadataRepository, row: SongEntity, options: Set<MetadataEnricherOption>) {
        try {
            repository.enrichQuietly(
                songId = row.id,
                input = MetadataInput(
                    title = row.title,
                    artist = row.artist,
                    album = row.album,
                    durationMs = row.durationMs.takeIf { it > 0L },
                    sourceUrl = LibraryStreams.parse(row.mediaUri)?.sourceUrl,
                ),
                options = options,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // The library enricher retries it later; one miss mustn't stop the rest.
            Log.w(TAG, "details failed for ${row.artist} - ${row.title}", error)
        }
        _status.update { it.copy(checked = it.checked + 1) }
    }

    /** An empty chart mostly means Last.fm didn't answer. Going on with it would take every song brought in before out of the library. */
    private class NoChartException(val refused: Boolean) : Exception(
        if (refused) "Last.fm shares charts only with API keys that have Last.fm Pro" else "Last.fm sent no songs for this period",
    )

    private data class LibraryPick(val id: Long, val track: RemoteTrack)

    /**
     * Puts [picks] in the library. Songs already there as online rows are reused without a search, so only new chart
     * entries cost a lookup; those run a few at a time and land in batches, so the library fills while it works.
     * Songs the user removed from the library stay out.
     */
    private suspend fun addToLibrary(picks: List<LastFmTrackPlayCount>): List<LibraryPick> {
        _status.update { it.copy(stage = LastFmImportStage.FINDING, checked = 0, total = picks.size) }
        val reuse = prefs.getInt(KEY_PICKER_VERSION, 0) >= PICKER_VERSION
        val repicked = prefs.getStringSet(KEY_REPICKED, emptySet()).orEmpty()
        val rows = indexer.streamRows().associateBy { onlineTrackKey(it.title, it.artist) }
        val added = ArrayList<LibraryPick>(picks.size)
        val toFind = ArrayList<LastFmTrackPlayCount>()
        for (pick in picks) {
            val row = rows[onlineTrackKey(pick.name, pick.artist)]
            when {
                row?.isDeleted == true -> Unit
                row == null || (!reuse && onlineTrackKey(pick.name, pick.artist) !in repicked) -> toFind += pick
                else -> {
                    val reused = row.toPick()
                    if (reused != null) added += reused else toFind += pick
                }
            }
        }
        _status.update { it.copy(checked = picks.size - toFind.size) }
        val permits = Semaphore(RESOLVE_PARALLELISM)
        for (batch in toFind.chunked(RESOLVE_BATCH)) {
            val found = coroutineScope {
                batch.map { pick ->
                    async {
                        permits.withPermit { find(pick) }.also { _status.update { it.copy(checked = it.checked + 1) } }
                    }
                }.awaitAll()
            }.filterNotNull()
            val taken = added.mapTo(HashSet()) { it.id }
            val fresh = found.map { it.toLibraryItem() to it }
                .filter { (item, _) -> taken.add(item.id) }
                .distinctBy { (item, _) -> item.sourceUri }
            indexer.indexStreams(fresh.map { it.first })
            fresh.mapTo(added) { (item, track) -> LibraryPick(item.id, track) }
            rememberRepicked(batch)
        }
        return added.distinctBy(LibraryPick::id)
    }

    private fun rememberRepicked(batch: List<LastFmTrackPlayCount>) {
        if (prefs.getInt(KEY_PICKER_VERSION, 0) >= PICKER_VERSION) return
        val done = prefs.getStringSet(KEY_REPICKED, emptySet()).orEmpty()
        prefs.edit { putStringSet(KEY_REPICKED, done + batch.map { onlineTrackKey(it.name, it.artist) }) }
    }

    private suspend fun find(pick: LastFmTrackPlayCount): RemoteTrack? {
        val queries = listOf("${pick.artist} ${pick.name}", "${pick.artist} ${pick.name} official audio")
        val hit = queries.firstNotNullOfOrNull { query ->
            try {
                streamingRepository.libraryUpload(title = pick.name, artist = pick.artist, query = query, limit = SEARCH_LIMIT)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } ?: return null
        return hit.copy(title = pick.name, artist = pick.artist, thumbnailUrl = hit.thumbnailUrl ?: pick.artworkUrl)
    }

    private fun SongEntity.toPick(): LibraryPick? {
        val target = LibraryStreams.parse(mediaUri) ?: return null
        return LibraryPick(
            id = id,
            track = RemoteTrack(
                sourceId = target.sourceUrl,
                sourceUrl = target.sourceUrl,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                thumbnailUrl = artworkUri,
                backend = target.backend,
            ),
        )
    }

    private fun RemoteTrack.toLibraryItem(): RawScanItem {
        val name = title.trim()
        return RawScanItem(
            id = LibraryStreams.idOf(onlineTrackKey(name, artist.orEmpty().trim())),
            displayName = name,
            title = name,
            artist = artist.orEmpty().trim(),
            // Uploads without an album read as singles, as streaming services list them.
            album = album?.trim()?.takeIf(String::isNotEmpty) ?: name,
            durationMs = durationMs,
            trackNumber = 0,
            year = 0,
            sourceUri = LibraryStreams.uriOf(backend, sourceUrl),
            artworkUri = thumbnailUrl,
            dateModifiedSec = 0L,
            sizeBytes = 0L,
        )
    }

    /** Online rows whose song is now a file on the device give way to it. */
    private suspend fun swapDownloaded() {
        for (row in indexer.streamRows()) {
            val local = deviceCopyOf(row.title, row.artist) ?: continue
            indexer.replaceStream(streamId = row.id, localId = local.id)
        }
    }

    private suspend fun removeAll() = mutex.withLock {
        val rows = indexer.streamRows()
        if (rows.isNotEmpty()) indexer.removeStreams(rows.map { it.id }, keepPlaylisted = false)
        removeLegacyPlaylist()
        prefs.edit { remove(KEY_CONFIG).remove(KEY_SONG_COUNT) }
        _status.value = LastFmImportStatus(lastRunAtMs = _status.value.lastRunAtMs)
    }

    /** Earlier versions kept the picks in a "From Last.fm" playlist instead of the library. */
    private suspend fun removeLegacyPlaylist() {
        val stored = prefs.getLong(KEY_LEGACY_PLAYLIST, -1L)
        if (stored <= 0L) return
        runCatching {
            val repository = playlistRepository.get()
            repository.clearResolvedOnlineTracks(stored)
            repository.observePlaylist(stored).firstOrNull()?.let { repository.deletePlaylist(it.id) }
        }
        prefs.edit { remove(KEY_LEGACY_PLAYLIST) }
    }

    private fun isDue(): Boolean = System.currentTimeMillis() - prefs.getLong(KEY_LAST_RUN, 0L) > DAY_MS

    private fun configKey(config: LastFmLibraryImport): String = "$CONFIG_VERSION:${config.copy(enabled = true)}"

    private companion object {
        const val PREFS_NAME = "lastfm_library_import"
        const val KEY_LAST_RUN = "last_run"
        const val KEY_CONFIG = "config"
        const val KEY_SONG_COUNT = "song_count"
        const val KEY_PICKER_VERSION = "picker_version"
        const val KEY_REPICKED = "repicked"

        /** Bump when [LibraryUploadPicker] changes, so stored picks are looked up again once. */
        const val PICKER_VERSION = 4
        const val KEY_LEGACY_PLAYLIST = "playlist_id"
        const val KEY_DOWNLOADED = "downloaded_urls"

        /** Bumped when picks are stored differently, so the next launch re-syncs instead of waiting a day. */
        const val CONFIG_VERSION = 3
        const val SETTLE_MS = 2_000L
        const val DAY_MS = 24 * 60 * 60 * 1_000L
        const val CHART_HEADROOM = 3
        const val MIN_PLAYS = 3
        const val LIBRARY_MATCH = 0.75f
        const val TAG_LOOKUP_PARALLELISM = 4
        const val RESOLVE_PARALLELISM = 4
        const val ENRICH_PARALLELISM = 5
        const val COMMENTS_PREFIX = "COMMENTS_"
        const val TAG = "LastFmLibraryImport"
        const val RESOLVE_BATCH = 8
        const val SEARCH_LIMIT = 12
    }
}
