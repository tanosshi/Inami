package com.tanos.inami.data

import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.impl.M3uPlaylistImporter
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamSource
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ResolveStatus {
    data object Idle : ResolveStatus
    data class Running(val currentTitle: String, val done: Int, val total: Int) : ResolveStatus
    data class Completed(val resolved: Int, val failed: Int) : ResolveStatus
}

sealed interface ResolveItemState {
    data object Pending : ResolveItemState
    data object Searching : ResolveItemState
    data object AddedOnline : ResolveItemState
    data object Downloading : ResolveItemState
    data object Downloaded : ResolveItemState
    data class Failed(val reason: String) : ResolveItemState
}

data class ResolveItem(
    val id: Int,
    val sourceEntry: String,
    val displayTitle: String,
    val query: String,
    val state: ResolveItemState,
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
)

/**
 * Resolves playlist-import entries that had no local match: searches the preferred provider
 * engine and either records the match as an online row on the playlist or downloads it into
 * the library (per the "Download resolved songs" setting). Lives in the application scope so
 * a run survives navigation; the UI observes [status]/[items]/[logs].
 */
@Singleton
class PlaylistResolveController @Inject constructor(
    private val settings: SettingsRepository,
    private val playlists: PlaylistRepository,
    private val youtubeMusic: Lazy<YouTubeMusicRepository>,
    private val soulseek: Lazy<SoulseekRepository>,
    private val streaming: Lazy<StreamingRepository>,
    private val downloads: DownloadRepository,
    private val library: LibraryRepository,
    private val metadata: Lazy<MetadataRepository>,
    @ApplicationContext context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val diagnosticsPrefs =
        context.applicationContext.getSharedPreferences(DIAGNOSTICS_PREFS, Context.MODE_PRIVATE)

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

    private var runJob: Job? = null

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
        runJob = appScope.launch {
            var anyDownloaded = false
            initial.forEachIndexed { index, item ->
                _status.value = ResolveStatus.Running(item.displayTitle, index, initial.size)
                updateItem(item.id) { ResolveItemState.Searching }
                runCatching { resolveOne(playlistId, item) }
                    .onFailure { error ->
                        Log.w(TAG, "resolve failed for ${item.displayTitle}", error)
                        updateItem(item.id) {
                            ResolveItemState.Failed(error.message ?: "Unexpected error")
                        }
                        log("Failed: ${item.displayTitle} — ${error.message ?: "unexpected error"}", isError = true)
                    }
                if (_items.value.firstOrNull { it.id == item.id }?.state == ResolveItemState.Downloaded) {
                    anyDownloaded = true
                }
            }
            if (anyDownloaded) {
                runCatching { metadata.get().triggerEnrichment() }
            }
            finishRun()
        }
        return true
    }

    fun openRetryPicker(itemId: Int) {
        val item = _items.value.firstOrNull { it.id == itemId } ?: return
        _retryPicker.value = ResolveRetryPickerState(item, item.query, emptyList(), isSearching = true)
        appScope.launch {
            val result = runCatching {
                streaming.get().search(item.query).first { it !is InamiResult.Loading }
            }.getOrNull()
            val candidates = (result as? InamiResult.Success)?.data.orEmpty()
            _retryPicker.value = _retryPicker.value
                ?.takeIf { it.item.id == itemId }
                ?.copy(candidates = candidates, isSearching = false)
        }
    }

    fun dismissRetryPicker() {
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
                updateItem(item.id) { ResolveItemState.Failed(error.message ?: "Unexpected error") }
                log("Retry failed: ${item.displayTitle} — ${error.message ?: "unexpected error"}", isError = true)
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
        val canSoulseek = current.soulseekSearchEnabled && current.resolveImportDownloadsEnabled
        val preferSoulseek = current.streamLikeDownloadSource == StreamLikeDownloadSource.SOULSEEK

        when {
            preferSoulseek && canSoulseek -> resolveViaSoulseek(playlistId, item, current.defaultDownloadFormat, current.downloadTreeUri)
            canYtm -> resolveViaYouTubeMusic(playlistId, item, current.resolveImportDownloadsEnabled, current.defaultDownloadFormat, current.downloadTreeUri)
            current.soulseekSearchEnabled && !current.resolveImportDownloadsEnabled -> {
                updateItem(item.id) {
                    ResolveItemState.Failed("Enable \"Download resolved songs\" to resolve via Soulseek")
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
            youtubeMusic.get().searchTrack(item.query).getOrNull()
        }
        if (track == null) {
            updateItem(item.id) { ResolveItemState.Failed("No YouTube Music match") }
            log("Failed: ${item.displayTitle} — no YouTube Music match", isError = true)
            return
        }
        if (downloadEnabled) {
            downloadViaYtDlp(playlistId, item, track, format, downloadTreeUri)
        } else {
            addOnlineRow(playlistId, item, track)
        }
    }

    private suspend fun resolveViaSoulseek(
        playlistId: Long,
        item: ResolveItem,
        format: DownloadFormat,
        downloadTreeUri: String?,
    ) {
        log("Searching Soulseek for \"${item.displayTitle}\"")
        val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(parsed.artist.orEmpty(), parsed.title)
        val ranked = soulseek.get().rankMatches(artist, title, preferLossless = format == DownloadFormat.FLAC)
        val best = ranked.best
        if (best == null) {
            updateItem(item.id) { ResolveItemState.Failed("No confident Soulseek match") }
            log("Failed: ${item.displayTitle} — no confident Soulseek match", isError = true)
            return
        }
        downloadSoulseekItem(playlistId, item, best, downloadTreeUri)
    }

    private suspend fun downloadSoulseekItem(
        playlistId: Long,
        item: ResolveItem,
        soulseekItem: SoulseekSearchItem,
        downloadTreeUri: String?,
    ) {
        updateItem(item.id) { ResolveItemState.Downloading }
        val result = soulseek.get().download(soulseekItem, downloadTreeUri)
        if (result.ok) {
            val fileName = soulseekItem.fileName.substringAfterLast('\\').substringAfterLast('/')
            mergeDownloadedIntoPlaylist(playlistId, item, locationLine = fileName)
            updateItem(item.id) { ResolveItemState.Downloaded }
            log("Downloaded from Soulseek: ${item.displayTitle}")
        } else {
            updateItem(item.id) { ResolveItemState.Failed(result.message ?: "Soulseek download failed") }
            log("Failed: ${item.displayTitle} — ${result.message ?: "Soulseek download failed"}", isError = true)
        }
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
            updateItem(item.id) { ResolveItemState.Failed("Choose a download folder in Settings > Downloads") }
            log("Failed: ${item.displayTitle} — no download folder set", isError = true)
            return
        }
        updateItem(item.id) { ResolveItemState.Downloading }
        val downloadId = downloads.enqueue(
            DownloadRequest(track = track, format = format, destTreeUri = tree, embedThumbnail = true),
        )
        val terminal = downloads.observeDownload(downloadId).first { state ->
            state is DownloadState.Completed || state is DownloadState.Failed || state is DownloadState.Cancelled
        }
        if (terminal is DownloadState.Completed) {
            mergeDownloadedIntoPlaylist(playlistId, item, locationLine = track.sourceUrl)
            updateItem(item.id) { ResolveItemState.Downloaded }
            log("Downloaded: ${item.displayTitle}")
        } else {
            val reason = (terminal as? DownloadState.Failed)?.reason ?: "Download did not complete"
            updateItem(item.id) { ResolveItemState.Failed(reason) }
            log("Failed: ${item.displayTitle} — $reason", isError = true)
        }
    }

    /** Rescans the download tree, then merge-syncs a one-song M3U so the new file joins the playlist. */
    private suspend fun mergeDownloadedIntoPlaylist(playlistId: Long, item: ResolveItem, locationLine: String) {
        library.rescan(ScanSource.SAF_TREE)
        val parsed = M3uPlaylistImporter.parseResolveQuery(item.sourceEntry)
        runCatching {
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
                softDeleteRemovals = false,
            )
        }.onFailure { Log.w(TAG, "playlist merge failed for ${item.displayTitle}", it) }
    }

    private suspend fun addOnlineRow(playlistId: Long, item: ResolveItem, track: RemoteTrack) {
        val existing = playlists.observeResolvedOnlineTracks(playlistId).first().map { it.sourceId }.toSet()
        if (track.sourceId !in existing) {
            playlists.addResolvedOnlineTracks(playlistId, listOf(track))
        }
        updateItem(item.id) { ResolveItemState.AddedOnline }
        log("Added online: ${item.displayTitle}")
    }

    private fun finishRun() {
        val snapshot = _items.value
        val failed = snapshot.count { it.state is ResolveItemState.Failed }
        val resolved = snapshot.count { it.state == ResolveItemState.AddedOnline || it.state == ResolveItemState.Downloaded }
        _status.value = ResolveStatus.Completed(resolved = resolved, failed = failed)
        log("Resolve finished: $resolved resolved, $failed failed")
    }

    private fun updateItem(itemId: Int, transform: (ResolveItemState) -> ResolveItemState) {
        _items.value = _items.value.map { item ->
            if (item.id == itemId) item.copy(state = transform(item.state)) else item
        }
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
        const val MAX_LOGS = 100
        const val DIAGNOSTICS_PREFS = "resolve_diagnostics"
        const val KEY_LOGS = "logs"
    }
}
