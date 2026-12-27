package com.tanos.inami.feature.library.playlist

import com.tanos.inami.common.userMessage

import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

/** Imports several YouTube playlist and Spotify playlist or album links at once and reports how each one is doing. */
internal class BulkPlaylistImporter(
    private val scope: CoroutineScope,
    private val settings: StateFlow<AppSettings>,
    private val playlistRepository: PlaylistRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val spotifySync: SpotifyPlaylistSync,
) {
    private val _items = MutableStateFlow<List<BulkPlaylistImportItem>>(emptyList())
    val items: StateFlow<List<BulkPlaylistImportItem>> = _items.asStateFlow()
    private var job: Job? = null

    fun start(rawUrls: String) {
        if (job?.isActive == true) return
        val requests = parseBulkPlaylistRequests(rawUrls)
        _items.value = requests.map { request ->
            if (request.validationError == null) {
                BulkPlaylistImportItem(request)
            } else {
                BulkPlaylistImportItem(
                    request = request,
                    status = BulkPlaylistImportStatus.FAILED,
                    error = request.validationError,
                )
            }
        }
        if (requests.none { it.playlistId != null }) return
        if (!settings.value.streamingEnabled) {
            _items.update { items ->
                items.map { item ->
                    if (item.request.playlistId == null) item else item.copy(
                        status = BulkPlaylistImportStatus.FAILED,
                        error = "Online music is off. Turn on YouTube in Settings › Accounts & sources to import.",
                    )
                }
            }
            return
        }
        job = scope.launch {
            val permits = Semaphore(PARALLEL_IMPORTS)
            requests.filter { it.playlistId != null }.map { request ->
                async {
                    permits.withPermit {
                        when (request.source) {
                            BulkPlaylistSource.YOUTUBE -> importPublicPlaylist(request)
                            BulkPlaylistSource.SPOTIFY -> importSpotifyPlaylist(request)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    fun retry(key: String) {
        val item = _items.value.firstOrNull { it.request.key == key } ?: return
        if (item.status == BulkPlaylistImportStatus.IMPORTING) return
        val request = item.request
        if (request.playlistId == null || !settings.value.streamingEnabled) return
        scope.launch {
            when (request.source) {
                BulkPlaylistSource.YOUTUBE -> importPublicPlaylist(request)
                BulkPlaylistSource.SPOTIFY -> importSpotifyPlaylist(request)
            }
        }
    }

    fun clear() {
        _items.value = emptyList()
    }

    private suspend fun importPublicPlaylist(request: BulkPlaylistRequest) {
        val playlistId = request.playlistId ?: return
        updateItem(request.key) {
            it.copy(status = BulkPlaylistImportStatus.IMPORTING, error = null)
        }
        var createdPlaylistId: Long? = null
        try {
            val metadata = youtubeMusicRepository.playlistMetadata(playlistId).getOrThrow()
            val tracks = youtubeMusicRepository.playlistTracks(playlistId, preferCache = false).getOrThrow()
            val existing = playlistRepository.crossSyncLinks()
                .firstOrNull { it.remotePlaylistId.removePrefix("VL") == playlistId }
            val localPlaylistId = existing?.localPlaylistId
                ?: playlistRepository.createPlaylist(metadata.title.ifBlank { "YouTube Music playlist" }).also {
                    createdPlaylistId = it
                }
            if (existing == null || existing.autoLinked) {
                playlistRepository.linkYouTubeMusicPlaylist(
                    localPlaylistId = localPlaylistId,
                    remotePlaylistId = existing?.remotePlaylistId ?: playlistId,
                    missingTrackPolicy = existing?.missingTrackPolicy ?: CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                    autoLinked = false,
                    followOnly = true,
                    fromYouTubeMusic = true,
                )
            }
            if (existing?.autoLinked == true) playlistRepository.renamePlaylist(localPlaylistId, metadata.title)
            playlistRepository.setPlaylistCover(localPlaylistId, metadata.thumbnailUrl)
            val now = Instant.now().epochSecond
            playlistRepository.recordYouTubeMusicRemoteItems(
                remotePlaylistId = existing?.remotePlaylistId ?: playlistId,
                tracks = tracks,
                firstLoad = existing?.lastSyncedAtSec == null,
                loadedAtSec = now,
            )
            playlistRepository.markYouTubeMusicPlaylistSynced(localPlaylistId, now)
            updateItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.SUCCEEDED,
                    playlist = metadata.copy(trackCount = metadata.trackCount ?: tracks.size),
                    error = null,
                )
            }
        } catch (error: CancellationException) {
            createdPlaylistId?.let { playlistRepository.removeFailedImport(it) }
            throw error
        } catch (error: Throwable) {
            createdPlaylistId?.let { playlistRepository.removeFailedImport(it) }
            updateItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.FAILED,
                    error = error.userMessage ?: "Could not import this playlist",
                )
            }
        }
    }

    private suspend fun importSpotifyPlaylist(request: BulkPlaylistRequest) {
        val playlistId = request.playlistId ?: return
        updateItem(request.key) {
            it.copy(status = BulkPlaylistImportStatus.IMPORTING, note = null, error = null)
        }
        try {
            val imported = spotifySync.read(playlistId)
            updateItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.SUCCEEDED,
                    playlist = imported.playlist,
                    localPlaylistId = imported.localPlaylistId,
                    note = imported.note,
                    error = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            updateItem(request.key) {
                it.copy(
                    status = BulkPlaylistImportStatus.FAILED,
                    note = null,
                    error = error.message?.takeIf(String::isNotBlank)
                        ?: "Could not import this from Spotify",
                )
            }
        }
    }

    private fun updateItem(
        key: String,
        transform: (BulkPlaylistImportItem) -> BulkPlaylistImportItem,
    ) {
        _items.update { items ->
            items.map { item -> if (item.request.key == key) transform(item) else item }
        }
    }

    private companion object {
        const val PARALLEL_IMPORTS = 3
    }
}
