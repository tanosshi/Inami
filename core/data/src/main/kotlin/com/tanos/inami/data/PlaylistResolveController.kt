package com.tanos.inami.data

import com.tanos.inami.common.LocalBackend
import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.impl.M3uPlaylistImporter
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.isFullLengthUpload
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.effectiveDownloadSource
import com.tanos.inami.model.StreamSource
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ResolveStatus {
    data object Idle : ResolveStatus
    data class Running(val currentTitle: String, val done: Int, val total: Int, val stopping: Boolean = false) : ResolveStatus
    data class Completed(val resolved: Int, val failed: Int) : ResolveStatus
}

sealed interface ResolveItemState {
    data object Pending : ResolveItemState
    data object Searching : ResolveItemState
    data object AddedOnline : ResolveItemState
    data object Downloading : ResolveItemState
    data object Downloaded : ResolveItemState
    data class Failed(val reason: String) : ResolveItemState

    /** The run was stopped before this song had its turn. */
    data object Stopped : ResolveItemState
}

data class ResolveItem(
    val id: Int,
    val sourceEntry: String,
    val displayTitle: String,
    val query: String,
    val state: ResolveItemState,
    val artworkUrl: String? = null,
)

data class ResolveLogEntry(
    val timestampMillis: Long,
    val message: String,
    val isError: Boolean,
)

data class ResolveRetryPickerState(
    val item: ResolveItem,
    val query: String,
    val candidates: List<RemoteTrack>,
    val isSearching: Boolean,
    val searchFailed: Boolean = false,
)

/**
 * Resolves playlist-import entries that had no local match: searches the preferred provider
 * engine and either records the match as an online row on the playlist or downloads it into
 * the library (per the "Keep songs of imported playlists" setting). Lives in the application scope so
 * a run survives navigation; the UI observes [status]/[items]/[logs].
 */
@Singleton
class PlaylistResolveController @Inject constructor(
    private val settings: SettingsRepository,
    @param:LocalBackend private val playlists: PlaylistRepository,
    private val youtubeMusic: Lazy<YouTubeMusicRepository>,
    private val soulseekSlot: java.util.Optional<Lazy<SoulseekRepository>>,
    private val streaming: Lazy<StreamingRepository>,
    private val downloads: DownloadRepository,
    private val library: LibraryRepository,
    private val metadata: Lazy<MetadataRepository>,
    private val networkGate: DownloadNetworkGate,
    @ApplicationContext private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val diagnosticsPrefs =
        context.applicationContext.getSharedPreferences(DIAGNOSTICS_PREFS, Context.MODE_PRIVATE)

    private val coverLookups: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val coverLookupGate = Semaphore(COVER_LOOKUP_CONCURRENCY)

    private val _status = MutableStateFlow<ResolveStatus>(ResolveStatus.Idle)
    val status: StateFlow<ResolveStatus> = _status.asStateFlow()

    private val _items = MutableStateFlow<List<ResolveItem>>(emptyList())
    val items: StateFlow<List<ResolveItem>> = _items.asStateFlow()

    private val _logs = MutableStateFlow<List<ResolveLogEntry>>(emptyList())
    val logs: StateFlow<List<ResolveLogEntry>> = _logs.asStateFlow()

    private val _retryPicker = MutableStateFlow<ResolveRetryPickerState?>(null)
    val retryPicker: StateFlow<ResolveRetryPickerState?> = _retryPicker.asStateFlow()

    private val _activePlaylistId = MutableStateFlow<Long?>(null)
    val activePlaylistId: StateFlow<Long?> = _activePlaylistId.asStateFlow()

    private var pickerSearch: Job? = null

    @Volatile
    private var stopRequested = false

    init {
        restoreLogs()
    }

    /** Starts a resolve run; returns false (and does nothing) while another run is active. */
    fun start(playlistId: Long, notFound: List<PlaylistImportItem>): Boolean {
        if (_status.value is ResolveStatus.Running) return false
        if (notFound.isEmpty()) return false
        val initial = notFound.mapIndexed { index, item ->
            val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
            ResolveItem(
                id = index,
                sourceEntry = item.sourceEntry,
                displayTitle = listOfNotNull(parsed.artist, parsed.title).joinToString(" - "),
                query = listOfNotNull(parsed.artist, parsed.title).joinToString(" "),
                state = ResolveItemState.Pending,
            )
        }
        _items.value = initial
        _activePlaylistId.value = playlistId
        _status.value = ResolveStatus.Running(currentTitle = "", done = 0, total = initial.size)
        log("Resolving ${initial.size} missing song(s)")
        launchRun(playlistId, initial)
        return true
    }

    /** Goes through every song that has no match yet once more. */
    fun retryUnresolved() {
        if (_status.value is ResolveStatus.Running) return
        val playlistId = _activePlaylistId.value ?: return
        val open = _items.value.filter { it.state is ResolveItemState.Failed || it.state == ResolveItemState.Stopped }
        if (open.isEmpty()) return
        val ids = open.mapTo(HashSet()) { it.id }
        _items.update { items -> items.map { if (it.id in ids) it.copy(state = ResolveItemState.Pending) else it } }
        _status.value = ResolveStatus.Running(currentTitle = "", done = 0, total = open.size)
        log("Trying ${open.size} song(s) again")
        launchRun(playlistId, open)
    }

    /** The song being worked on is finished first, so no half-saved file is left behind. */
    fun stop() {
        if (_status.value !is ResolveStatus.Running) return
        stopRequested = true
        _status.update { if (it is ResolveStatus.Running) it.copy(stopping = true) else it }
    }

    private fun launchRun(playlistId: Long, queue: List<ResolveItem>) {
        stopRequested = false
        appScope.launch {
            var anyDownloaded = false
            for ((index, item) in queue.withIndex()) {
                if (stopRequested) break
                _status.value = ResolveStatus.Running(item.displayTitle, index, queue.size)
                updateItem(item.id) { ResolveItemState.Searching }
                runCatching { resolveOne(playlistId, item) }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "resolve failed for ${item.displayTitle}", error)
                        val message = error.toUserMessage("Could not resolve track")
                        updateItem(item.id) {
                            ResolveItemState.Failed(message)
                        }
                        log("Failed: ${item.displayTitle} — $message", isError = true)
                    }
                if (_items.value.firstOrNull { it.id == item.id }?.state == ResolveItemState.Downloaded) {
                    anyDownloaded = true
                }
            }
            if (stopRequested) {
                log("Stopped")
                _items.update { items ->
                    items.map { if (it.state == ResolveItemState.Pending) it.copy(state = ResolveItemState.Stopped) else it }
                }
            }
            if (anyDownloaded) {
                // Mirror BatchMetadataWorker's silent no-op gates so the user learns why
                // nothing was enriched instead of wondering.
                val current = settings.observeSettings().first()
                val hasSources = current.metadataEnricherOptions.isNotEmpty() || current.customMetadataProviders.any { it.enabled }
                when {
                    !hasSources -> log("Song info not looked up. Choose sources in Settings › Song info")
                    !current.autoEnrichEnabled -> log("Song info not looked up. Turn on Enrich new songs by itself in Settings › Song info")
                    else -> runCatching { metadata.get().enrichNewSongs() }
                }
            }
            finishRun()
        }
    }

    fun openRetryPicker(itemId: Int) {
        val item = _items.value.firstOrNull { it.id == itemId } ?: return
        searchCandidates(item, item.query)
    }

    /** Looks for the picker's song again under other words. */
    fun searchRetryPicker(query: String) {
        val item = _retryPicker.value?.item ?: return
        query.trim().takeIf { it.isNotEmpty() }?.let { searchCandidates(item, it) }
    }

    private fun searchCandidates(item: ResolveItem, query: String) {
        pickerSearch?.cancel()
        _retryPicker.value = ResolveRetryPickerState(item, query, emptyList(), isSearching = true)
        pickerSearch = appScope.launch {
            val result = runCatchingCancellable { streaming.get().search(query).first { it !is InamiResult.Loading } }
            val found = result as? InamiResult.Success
            _retryPicker.update { current ->
                current?.takeIf { it.item.id == item.id && it.query == query }
                    ?.copy(candidates = found?.data.orEmpty(), isSearching = false, searchFailed = found == null)
                    ?: current
            }
        }
    }

    fun dismissRetryPicker() {
        pickerSearch?.cancel()
        _retryPicker.value = null
    }

    /** Resolves [itemId] with a candidate the user chose in the diverse picker. */
    fun retryWith(itemId: Int, candidate: RemoteTrack) {
        val playlistId = _activePlaylistId.value ?: return
        val item = _items.value.firstOrNull { it.id == itemId } ?: return
        _retryPicker.value = null
        appScope.launch {
            runCatching {
                val current = settings.observeSettings().first()
                if (candidate.backend == StreamSource.SOULSEEK) {
                    // Soulseek results are peer files — the only way to materialize one is a download.
                    val soulseekItem = candidate.soulseekItem
                        ?: error("Missing Soulseek result details")
                    downloadSoulseekItem(playlistId, item, soulseekItem, current.downloadTreeUri)
                } else if (current.resolveImportDownloadsEnabled) {
                    downloadViaYtDlp(playlistId, item, candidate, current.defaultDownloadFormat, current.downloadTreeUri)
                } else {
                    addOnlineRow(playlistId, item, candidate)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                val message = error.toUserMessage("Couldn't resolve track")
                updateItem(item.id) { ResolveItemState.Failed(message) }
                log("Retry failed: ${item.displayTitle} — $message", isError = true)
            }
            if (_status.value !is ResolveStatus.Running) finishRun()
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
        diagnosticsPrefs.edit().remove(KEY_LOGS).apply()
    }

    private suspend fun resolveOne(playlistId: Long, item: ResolveItem) {
        val current = settings.observeSettings().first()
        val canYtm = current.streamingEnabled
        val canSoulseek = soulseekSlot.isPresent && current.soulseekEnabled && current.resolveImportDownloadsEnabled
        val preferSoulseek = current.effectiveDownloadSource == StreamLikeDownloadSource.SOULSEEK

        when {
            preferSoulseek && canSoulseek -> try {
                resolveViaSoulseek(playlistId, item, current.defaultDownloadFormat, current.downloadTreeUri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!canYtm) throw error
                log("Soulseek: ${error.toUserMessage("not available")} Trying YouTube Music.")
                resolveViaYouTubeMusic(playlistId, item, downloadEnabled = true, current.defaultDownloadFormat, current.downloadTreeUri)
            }
            canYtm -> resolveViaYouTubeMusic(playlistId, item, current.resolveImportDownloadsEnabled, current.defaultDownloadFormat, current.downloadTreeUri)
            soulseekSlot.isPresent && current.soulseekEnabled && !current.resolveImportDownloadsEnabled -> {
                updateItem(item.id) {
                    ResolveItemState.Failed("Soulseek can only save songs. Turn on \"Keep songs of imported playlists\" in Downloads.")
                }
                log("Failed: ${item.displayTitle} — Soulseek needs downloads enabled", isError = true)
            }
            canSoulseek -> resolveViaSoulseek(playlistId, item, current.defaultDownloadFormat, current.downloadTreeUri)
            else -> {
                updateItem(item.id) { ResolveItemState.Failed("No provider engine enabled") }
                log("Failed: ${item.displayTitle} — no provider engine enabled", isError = true)
            }
        }
    }

    private suspend fun resolveViaYouTubeMusic(
        playlistId: Long,
        item: ResolveItem,
        downloadEnabled: Boolean,
        format: DownloadFormat,
        downloadTreeUri: String?,
    ) {
        log("Searching YouTube Music for \"${item.displayTitle}\"")
        val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
        val track = if (parsed.videoId != null) {
            RemoteTrack(
                sourceId = parsed.videoId,
                sourceUrl = "https://music.youtube.com/watch?v=${parsed.videoId}",
                title = parsed.title,
                artist = parsed.artist,
                durationMs = 0L,
                thumbnailUrl = null,
                backend = StreamSource.NEWPIPE,
            )
        } else {
            findOnlineTrack(item, parsed)
        }
        if (track == null) {
            updateItem(item.id) { ResolveItemState.Failed("No confident match found") }
            log("Failed: ${item.displayTitle} — no confident match found", isError = true)
            return
        }
        if (downloadEnabled) {
            downloadViaYtDlp(playlistId, item, track, format, downloadTreeUri)
        } else {
            addOnlineRow(playlistId, item, track)
        }
    }

    private fun matchScore(parsed: M3uPlaylistImporter.ResolveQuery, candidate: RemoteTrack): Double =
        resolveMatchScore(parsed.artist, parsed.title, candidate.artist, candidate.title)

    /**
     * Query ladder: catalog fast path, then plain YouTube search with progressively broader
     * queries — full artist, artist before the first separator (& , ; +), title alone —
     * scoring every candidate and accepting the best confident match.
     */
    private suspend fun findOnlineTrack(
        item: ResolveItem,
        parsed: M3uPlaylistImporter.ResolveQuery,
    ): RemoteTrack? {
        // Rung 0: InnerTube "Songs" catalog search — high precision when it hits, but blind to
        // uploader-hosted tracks; only accepted when the fuzzy score agrees.
        val catalogHit = runCatching { youtubeMusic.get().searchTrack(item.query).getOrNull() }.getOrNull()
        if (catalogHit != null && matchScore(parsed, catalogHit) >= MIN_MATCH_SCORE) return catalogHit

        val queries = resolveQueryLadder(item.query, parsed.artist, parsed.title)

        // Note: with "Strict search" on, results past the first 3 must contain every query
        // token — the broader rungs (fewer tokens) still recover uploader-hosted tracks.
        queries.forEachIndexed { index, query ->
            if (index > 0) log("Retrying with broader query \"$query\"")
            val result = runCatching {
                streaming.get().search(query, limit = RESOLVE_SEARCH_LIMIT).first { it !is InamiResult.Loading }
            }.getOrNull()
            val streamable = (result as? InamiResult.Success)?.data.orEmpty().filter { it.backend != StreamSource.SOULSEEK }
            // A slowed edit, cover or store preview scores as well on names alone; only fall back to one when nothing else is there.
            val takes = streamable.filter { isFullLengthUpload(it) && !TrackMatching.isOtherVersion(parsed.title, it.title) }
            val best = takes.ifEmpty { streamable }
                .map { it to matchScore(parsed, it) }
                .maxByOrNull { it.second }
            if (best != null && best.second >= MIN_MATCH_SCORE) {
                log("Matched \"${best.first.artist ?: "?"} - ${best.first.title}\" (score ${"%.2f".format(best.second)})")
                return best.first
            }
        }
        // Nothing confident — fall back to the unverified catalog hit so this path is never
        // worse than the previous take-first behavior.
        if (catalogHit != null) log("Using unverified catalog match for \"${item.displayTitle}\"")
        return catalogHit
    }

    private fun soulseek(): SoulseekRepository = soulseekSlot.get().get()

    private suspend fun resolveViaSoulseek(
        playlistId: Long,
        item: ResolveItem,
        format: DownloadFormat,
        downloadTreeUri: String?,
    ) {
        val best = findOnSoulseek(item, format)
        if (best == null) {
            updateItem(item.id) { ResolveItemState.Failed("No confident Soulseek match") }
            log("Failed: ${item.displayTitle} — no confident Soulseek match", isError = true)
            return
        }
        downloadSoulseekItem(playlistId, item, best, downloadTreeUri)
    }

    private suspend fun findOnSoulseek(item: ResolveItem, format: DownloadFormat): SoulseekSearchItem? {
        log("Searching Soulseek for \"${item.displayTitle}\"")
        val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(parsed.artist.orEmpty(), parsed.title)
        val lossless = format == DownloadFormat.FLAC
        soulseek().rankMatches(artist, title, preferLossless = lossless).best?.let { return it }
        // Fallback: retry with only the artist before the first separator (& , ; + / feat).
        val primary = SoulseekMatching.primaryArtist(artist) ?: return null
        log("Retrying Soulseek with primary artist \"$primary\"")
        return soulseek().rankMatches(primary, title, preferLossless = lossless).best
    }

    private suspend fun downloadSoulseekItem(
        playlistId: Long,
        item: ResolveItem,
        soulseekItem: SoulseekSearchItem,
        downloadTreeUri: String?,
    ) {
        updateItem(item.id) { ResolveItemState.Downloading }
        if (networkGate.mustWaitNow()) log("${item.displayTitle} waits for Wi-Fi")
        val result = soulseek().download(soulseekItem, downloadTreeUri)
        if (result.ok) {
            val fileName = soulseekItem.fileName.substringAfterLast('\\').substringAfterLast('/')
            mergeDownloadedIntoPlaylist(playlistId, item, locationLine = fileName, savedFile = result.localFile)
            updateItem(item.id) { ResolveItemState.Downloaded }
            log("Downloaded from Soulseek: ${item.displayTitle}")
        } else {
            updateItem(item.id) { ResolveItemState.Failed(result.message ?: "Soulseek download failed") }
            log("Failed: ${item.displayTitle} — ${result.message ?: "Soulseek download failed"}", isError = true)
        }
        PlaybackHaptics.playCastSearch(context)
    }

    private suspend fun downloadViaYtDlp(
        playlistId: Long,
        item: ResolveItem,
        track: RemoteTrack,
        format: DownloadFormat,
        downloadTreeUri: String?,
    ) {
        val tree = downloadTreeUri?.takeIf { it.isNotBlank() }
        if (tree == null) {
            updateItem(item.id) { ResolveItemState.Failed("Choose a download folder in Settings › Downloads") }
            log("Failed: ${item.displayTitle} — no download folder set", isError = true)
            return
        }
        updateItem(item.id) { ResolveItemState.Downloading }
        val downloadId = try {
            downloads.enqueue(DownloadRequest(track = track, format = format, destTreeUri = tree, embedThumbnail = true))
        } catch (error: DownloadFolderException) {
            updateItem(item.id) { ResolveItemState.Failed(error.problem.message) }
            log("Failed: ${item.displayTitle} — ${error.problem.reason}", isError = true)
            return
        }
        val terminal = downloads.observeDownload(downloadId).first { state ->
            state is DownloadState.Completed || state is DownloadState.Failed || state is DownloadState.Cancelled ||
                state is DownloadState.WaitingForPermission
        }
        if (terminal is DownloadState.Completed) {
            mergeDownloadedIntoPlaylist(
                playlistId = playlistId,
                item = item,
                locationLine = track.sourceUrl,
                savedFile = terminal.libraryUri,
                resolvedSourceId = track.sourceId,
            )
            showArtwork(item.id, track.thumbnailUrl)
            updateItem(item.id) { ResolveItemState.Downloaded }
            log("Downloaded: ${item.displayTitle}")
        } else {
            val reason = when (terminal) {
                is DownloadState.Failed -> terminal.reason
                is DownloadState.WaitingForPermission -> terminal.reason
                else -> "Download did not complete"
            }
            updateItem(item.id) { ResolveItemState.Failed(reason) }
            log("Failed: ${item.displayTitle} — $reason", isError = true)
        }
    }

    /**
     * Enqueues a rescan and suspends until the scan worker settles. rescan() only ENQUEUES the
     * scan worker; scanState still holds the previous value (Idle or a stale Done) until the
     * worker actually starts — so wait for a Scanning transition first (bounded), then for
     * Done/Error. Timeouts fall through: proceeding is never worse than fire-and-forget.
     */
    private suspend fun rescanAndAwaitSettled(source: ScanSource) {
        val states = library.observeScanState()
        library.rescan(source)
        withTimeoutOrNull(SCAN_SETTLE_TIMEOUT_MS) {
            val started = withTimeoutOrNull(SCAN_START_TIMEOUT_MS) {
                states.first { it is ScanState.Scanning }
            } != null
            if (started) states.first { it !is ScanState.Scanning }
        } ?: log("Library scan is taking long — continuing without waiting")
    }

    /** Makes sure the saved file is in the library, then merge-syncs a one-song M3U so the new file joins the playlist. */
    private suspend fun mergeDownloadedIntoPlaylist(
        playlistId: Long,
        item: ResolveItem,
        locationLine: String,
        savedFile: String?,
        resolvedSourceId: String? = null,
    ) {
        if (savedFile == null || !library.hasFile(savedFile)) rescanAndAwaitSettled(ScanSource.SAF_TREE)
        val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
        val syncResult = runCatching {
            playlists.syncLinkedPlaylist(
                playlistId = playlistId,
                m3uContent = buildString {
                    appendLine("#EXTM3U")
                    append("#EXTINF:0,")
                    if (!parsed.artist.isNullOrBlank()) append(parsed.artist).append(" - ")
                    appendLine(parsed.title)
                    appendLine(locationLine)
                },
                replaceExisting = false,
                firstSync = false,
                syncedAtSec = Instant.now().epochSecond,
            )
        }.onFailure { Log.w(TAG, "playlist merge failed for ${item.displayTitle}", it) }
        val localSongId = syncResult.getOrNull()?.added?.singleOrNull()?.matchedSongId ?: return
        val existingOnlineTracks = playlists.observeResolvedOnlineTracks(playlistId).first()
        val existingOnlineTrack = existingOnlineTracks
            .firstOrNull { resolvedSourceId != null && it.sourceId == resolvedSourceId }
            ?: existingOnlineTracks
                .maxByOrNull { matchScore(parsed, it) }
                ?.takeIf { matchScore(parsed, it) >= MIN_MATCH_SCORE }
        if (existingOnlineTrack != null) {
            playlists.replaceOnlineTrackWithLocal(
                playlistId = playlistId,
                remoteTrackId = existingOnlineTrack.sourceId,
                localSongId = localSongId,
            )
        }
    }

    private suspend fun addOnlineRow(playlistId: Long, item: ResolveItem, track: RemoteTrack) {
        // Search results often carry no artist (NewPipe uploader gaps) — fall back to the
        // artist parsed from the import entry so the row shows a real name.
        val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
        val named = if (track.artist.isNullOrBlank() && !parsed.artist.isNullOrBlank()) {
            track.copy(artist = parsed.artist)
        } else {
            track
        }
        val enriched = withOnlineDetails(named)
        val existing = playlists.observeResolvedOnlineTracks(playlistId).first().map { it.sourceId }.toSet()
        if (enriched.sourceId !in existing) {
            playlists.addResolvedOnlineTracks(playlistId, listOf(enriched))
        }
        showArtwork(item.id, enriched.thumbnailUrl)
        updateItem(item.id) { ResolveItemState.AddedOnline }
        log("Added online: ${item.displayTitle}")
    }

    // Search publishes covers after its first results, which resolve never waits for, so the row asks for one itself.
    private suspend fun withOnlineDetails(track: RemoteTrack): RemoteTrack {
        val current = settings.observeSettings().first()
        if (current.networking.isOffline) return track
        val identified = if (current.autoEnrichEnabled) {
            runCatchingCancellable { streaming.get().cleanTrackMetadata(track) } ?: track
        } else {
            track
        }
        if (identified.thumbnailUrl != track.thumbnailUrl && !identified.thumbnailUrl.isNullOrBlank()) return identified
        return runCatchingCancellable { streaming.get().withAlbumCover(identified) } ?: identified
    }

    /** Each row is looked up once per app run; a found cover is saved, so it is never fetched again. */
    fun fillMissingCovers(playlistId: Long) {
        appScope.launch {
            val current = settings.observeSettings().first()
            if (!current.networking.looksUpByItself || !current.improveStreamedAlbumCovers) return@launch
            val rows = playlists.observeResolvedOnlineTracks(playlistId).first() +
                playlists.observeCrossSyncOnlineTracks(playlistId).first()
            rows.filter { it.thumbnailUrl.isNullOrBlank() && coverLookups.add(it.sourceId) }.forEach { row ->
                launch {
                    coverLookupGate.withPermit {
                        val covered = runCatchingCancellable { streaming.get().withAlbumCover(row) } ?: return@withPermit
                        covered.thumbnailUrl?.takeIf { it.isNotBlank() }
                            ?.let { playlists.backfillOnlineTrackArtwork(row.sourceId, it) }
                        if (row.artist.isNullOrBlank()) {
                            covered.artist?.takeIf { it.isNotBlank() }
                                ?.let { playlists.backfillOnlineTrackArtist(row.sourceId, it) }
                        }
                    }
                }
            }
        }
    }

    private suspend fun <T> runCatchingCancellable(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "Online details lookup failed", error)
        null
    }

    private fun finishRun() {
        val snapshot = _items.value
        val failed = snapshot.count { it.state is ResolveItemState.Failed }
        val resolved = snapshot.count { it.state == ResolveItemState.AddedOnline || it.state == ResolveItemState.Downloaded }
        _status.value = ResolveStatus.Completed(resolved = resolved, failed = failed)
        log("Resolve finished: $resolved resolved, $failed failed")
    }

    private fun updateItem(itemId: Int, transform: (ResolveItemState) -> ResolveItemState) {
        _items.update { items ->
            items.map { item -> if (item.id == itemId) item.copy(state = transform(item.state)) else item }
        }
    }

    private fun showArtwork(itemId: Int, url: String?) {
        if (url.isNullOrBlank()) return
        _items.update { items -> items.map { if (it.id == itemId) it.copy(artworkUrl = url) else it } }
    }

    private fun log(message: String, isError: Boolean = false) {
        _logs.value = (_logs.value + ResolveLogEntry(System.currentTimeMillis(), message, isError))
            .takeLast(MAX_LOGS)
        persistLogs()
    }

    private fun persistLogs() {
        val array = JSONArray()
        _logs.value.forEach { entry ->
            array.put(
                JSONObject()
                    .put("timestampMillis", entry.timestampMillis)
                    .put("message", entry.message)
                    .put("isError", entry.isError),
            )
        }
        diagnosticsPrefs.edit().putString(KEY_LOGS, array.toString()).apply()
    }

    private fun restoreLogs() {
        val raw = diagnosticsPrefs.getString(KEY_LOGS, null) ?: return
        runCatching {
            val array = JSONArray(raw)
            _logs.value = buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        ResolveLogEntry(
                            timestampMillis = obj.getLong("timestampMillis"),
                            message = obj.getString("message"),
                            isError = obj.optBoolean("isError"),
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "PlaylistResolve"
        const val COVER_LOOKUP_CONCURRENCY = 3
        const val MAX_LOGS = 100
        const val RESOLVE_SEARCH_LIMIT = 15
        // Same scale as M3uPlaylistImporter.similarity (confident 0.82 / fallback 0.74).
        const val MIN_MATCH_SCORE = 0.75
        const val SCAN_START_TIMEOUT_MS = 10_000L
        const val SCAN_SETTLE_TIMEOUT_MS = 180_000L
        const val DIAGNOSTICS_PREFS = "resolve_diagnostics"
        const val KEY_LOGS = "logs"
    }
}

/**
 * Fuzzy score of a search candidate against the wanted artist/title. Title dominates — for
 * uploader-hosted tracks the candidate "artist" is the channel name and often noisy.
 * Top-level so the scoring rules stay unit-testable.
 */
internal fun resolveMatchScore(
    wantedArtist: String?,
    wantedTitle: String,
    candidateArtist: String?,
    candidateTitle: String,
): Double {
    // cleanForMatch strips "(Official Audio)"-style noise YouTube titles carry.
    val titleScore = M3uPlaylistImporter.similarity(
        M3uPlaylistImporter.canonical(SoulseekMatching.cleanForMatch(wantedTitle)),
        M3uPlaylistImporter.canonical(SoulseekMatching.cleanForMatch(candidateTitle)),
    )
    val artist = wantedArtist?.takeIf { it.isNotBlank() } ?: return titleScore
    val candidate = M3uPlaylistImporter.canonical(candidateArtist.orEmpty())
    val fullArtistScore = M3uPlaylistImporter.similarity(M3uPlaylistImporter.canonical(artist), candidate)
    val primaryArtistScore = SoulseekMatching.primaryArtist(artist)
        ?.let { M3uPlaylistImporter.similarity(M3uPlaylistImporter.canonical(it), candidate) }
        ?: 0.0
    val artistScore = maxOf(fullArtistScore, primaryArtistScore)
    var result = titleScore * 0.8 + artistScore * 0.2
    if (artistScore < 0.3 && titleScore < 0.95) result -= 0.05
    return result.coerceIn(0.0, 1.0)
}

/** Progressively broader search queries: full query, primary artist + title, title alone. */
internal fun resolveQueryLadder(fullQuery: String, artist: String?, title: String): List<String> =
    buildList {
        add(fullQuery)
        artist?.let { SoulseekMatching.primaryArtist(it) }?.let { add("$it $title") }
        if (!artist.isNullOrBlank()) add(title)
    }.distinct()
