package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import com.tanos.inami.data.NoTelemetry
import com.tanos.inami.data.TelemetryRepository
import java.time.Instant

@Singleton
internal class CrossSyncRepositoryImpl @Inject constructor(
    private val youtubeMusicRepository: YouTubeMusicRepository,
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val trackDownloader: CrossSyncTrackDownloader,
    private val telemetry: TelemetryRepository = NoTelemetry,
) : CrossSyncRepository {

    override suspend fun syncYouTubeMusic(
        strategy: CrossSyncStrategy,
        method: CrossSyncMethod,
    ): Result<CrossSyncReport> = syncYouTubeMusicLinks(null, strategy, method).recorded("all", strategy, method)

    override suspend fun syncYouTubeMusicPlaylist(
        localPlaylistId: Long,
        strategy: CrossSyncStrategy,
        method: CrossSyncMethod,
    ): Result<CrossSyncReport> =
        syncYouTubeMusicLinks(localPlaylistId, strategy, method).recorded("playlist", strategy, method)

    private fun Result<CrossSyncReport>.recorded(
        scope: String,
        strategy: CrossSyncStrategy,
        method: CrossSyncMethod,
    ): Result<CrossSyncReport> = also {
        val outcome = if (isSuccess) "ok" else "error"
        telemetry.record("crossSync", "$scope:${strategy.name}:${method.name}:$outcome")
    }

    // Launch sync, "Sync now", per-playlist sync and auto-download can overlap; one run at a time keeps them from
    // importing and queueing the same playlist twice.
    private val runLock = Mutex()

    private suspend fun syncYouTubeMusicLinks(
        localPlaylistId: Long?,
        strategy: CrossSyncStrategy,
        method: CrossSyncMethod,
    ): Result<CrossSyncReport> = runLock.withLock { runSync(localPlaylistId, strategy, method) }

    private suspend fun runSync(
        localPlaylistId: Long?,
        strategy: CrossSyncStrategy,
        method: CrossSyncMethod,
    ): Result<CrossSyncReport> = runCatching {
        val library = youtubeMusicRepository.refreshLibrary().getOrThrow()
        val remoteById = library.playlists.associateBy { it.id }
        // Auto-links only exist so an opened online playlist can show its online tracks;
        // they are not user-managed cross-sync targets, so leave them out of the run.
        val links = playlistRepository.crossSyncLinks()
            .filterNot { it.autoLinked }
            .filter { localPlaylistId == null || it.localPlaylistId == localPlaylistId }
        require(links.isNotEmpty()) {
            if (localPlaylistId == null) {
                "Link a local playlist to a YouTube Music playlist first."
            } else {
                "This playlist is not linked for cross-sync."
            }
        }
        var playlistsSynced = 0
        var tracksMatched = 0
        var tracksNotFound = 0
        var playlistsFailed = 0
        var downloadsQueued = 0
        var tracksPushed = 0
        var downloadsPaused = 0
        var blockedReason: String? = null
        var blockChecked = false
        // Checked once per run: every playlist shares the same download folder and Soulseek account.
        suspend fun downloadsBlocked(): Boolean {
            if (!blockChecked) {
                blockedReason = trackDownloader.downloadBlockedReason()
                blockChecked = true
            }
            return blockedReason != null
        }

        links.forEach { link ->
            val playlist = remoteById[link.remotePlaylistId]
            if (playlist == null) {
                playlistsFailed++
                return@forEach
            }
            youtubeMusicRepository.playlistTracks(link.remotePlaylistId, preferCache = false)
                .onSuccess { tracks ->
                    val syncedAtSec = Instant.now().epochSecond
                    val firstSync = link.lastSyncedAtSec == null
                    playlistRepository.recordYouTubeMusicRemoteItems(
                        remotePlaylistId = link.remotePlaylistId,
                        tracks = tracks,
                        firstLoad = firstSync,
                        loadedAtSec = syncedAtSec,
                    )
                    val merge = strategy == CrossSyncStrategy.ADDED_DATE
                    if (merge || link.primary == CrossSyncPrimary.LOCAL) {
                        tracksPushed += pushLocalAdditions(link, tracks, method)
                    }
                    if (!merge && link.primary == CrossSyncPrimary.LOCAL) {
                        playlistRepository.markYouTubeMusicPlaylistSynced(link.localPlaylistId, syncedAtSec)
                        playlistsSynced++
                        return@onSuccess
                    }
                    val log = playlistRepository.syncLinkedPlaylist(
                        playlistId = link.localPlaylistId,
                        m3uContent = tracks.toM3u(),
                        replaceExisting = !merge,
                        firstSync = firstSync,
                        syncedAtSec = syncedAtSec,
                    )
                    playlistRepository.markYouTubeMusicPlaylistSynced(link.localPlaylistId, syncedAtSec)
                    playlistsSynced++
                    tracksMatched += log.added.size
                    tracksNotFound += log.notFound.size
                    if (link.missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD) {
                        val missingUrls = log.notFound.mapTo(mutableSetOf()) { it.sourceEntry }
                        val requests = tracks.mapIndexedNotNull { position, track ->
                            track.takeIf { it.sourceUrl in missingUrls }
                                ?.let { CrossSyncDownloadRequest(it, position) }
                        }
                        if (requests.isNotEmpty() && downloadsBlocked()) {
                            downloadsPaused += requests.size
                        } else if (requests.isNotEmpty()) {
                            downloadsQueued += trackDownloader.enqueue(link.localPlaylistId, requests)
                        }
                    }
                }
                .onFailure { playlistsFailed++ }
        }

        if (playlistsSynced == 0 && playlistsFailed > 0) {
            error("YouTube Music playlists were found, but none of their tracks could be loaded.")
        }
        CrossSyncReport(
            playlistsSynced = playlistsSynced,
            tracksMatched = tracksMatched,
            tracksNotFound = tracksNotFound,
            playlistsFailed = playlistsFailed,
            downloadsQueued = downloadsQueued,
            tracksPushed = tracksPushed,
            downloadsPaused = downloadsPaused,
            downloadsPausedReason = blockedReason.takeIf { downloadsPaused > 0 },
        )
    }

    private suspend fun pushLocalAdditions(
        link: CrossSyncPlaylistLink,
        remoteTracks: List<RemoteTrack>,
        method: CrossSyncMethod,
    ): Int {
        val localSongs = playlistRepository.observePlaylistTracks(link.localPlaylistId).first()
        if (localSongs.isEmpty()) return 0
        val remoteIds = remoteTracks.mapTo(HashSet()) { it.sourceId }
        val toAdd = LinkedHashSet<String>()
        localSongs.forEach { song ->
            val videoId = resolveVideoId(song, method)
            if (videoId != null && videoId !in remoteIds) toAdd += videoId
        }
        if (toAdd.isEmpty()) return 0
        return youtubeMusicRepository.addToPlaylist(link.remotePlaylistId, toAdd.toList())
            .map { it.size }
            .getOrDefault(0)
    }

    private suspend fun resolveVideoId(song: Song, method: CrossSyncMethod): String? {
        val embedded = extractVideoId(song.streamSourceUrl) ?: extractVideoId(song.sourceUri)
        if (method == CrossSyncMethod.METHOD_A && embedded != null) return embedded
        val query = listOfNotNull(song.artist.takeIf { it.isNotBlank() }, song.title)
            .joinToString(" ")
            .trim()
        val searched = query.takeIf { it.isNotBlank() }
            ?.let { youtubeMusicRepository.searchTrack(it).getOrNull()?.sourceId }
        return searched ?: embedded
    }
}

private fun extractVideoId(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val marker = "watch?v="
    val index = url.indexOf(marker)
    if (index < 0) return null
    return url.substring(index + marker.length).substringBefore('&').takeIf { it.isNotBlank() }
}

private fun List<RemoteTrack>.toM3u(): String = buildString {
    appendLine("#EXTM3U")
    this@toM3u.forEach { track ->
        val durationSec = (track.durationMs / 1_000L).coerceAtLeast(0L)
        val artist = track.artist?.replace('\n', ' ')?.trim().orEmpty()
        val title = track.title.replace('\n', ' ').trim()
        append("#EXTINF:").append(durationSec).append(',')
        if (artist.isNotEmpty()) append(artist).append(" - ")
        appendLine(title)
        appendLine(track.sourceUrl)
    }
}
