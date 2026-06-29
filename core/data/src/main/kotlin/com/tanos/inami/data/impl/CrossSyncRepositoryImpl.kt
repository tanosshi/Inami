package com.tanos.inami.data.impl

import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.RemoteTrack
import javax.inject.Inject
import javax.inject.Singleton
import java.time.Instant

@Singleton
internal class CrossSyncRepositoryImpl @Inject constructor(
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val trackDownloader: CrossSyncTrackDownloader,
) : CrossSyncRepository {

    override suspend fun syncYouTubeMusic(strategy: CrossSyncStrategy): Result<CrossSyncReport> = runCatching {
        val library = youtubeMusicRepository.refreshLibrary().getOrThrow()
        val remoteById = library.playlists.associateBy { it.id }
        val links = playlistRepository.crossSyncLinks()
        require(links.isNotEmpty()) { "Link a local playlist to a YouTube Music playlist first." }
        var playlistsSynced = 0
        var tracksMatched = 0
        var tracksNotFound = 0
        var playlistsFailed = 0
        var downloadsQueued = 0

        links.forEach { link ->
            val playlist = remoteById[link.remotePlaylistId]
            if (playlist == null) {
                playlistsFailed++
                return@forEach
            }
            youtubeMusicRepository.playlistTracks(link.remotePlaylistId)
                .onSuccess { tracks ->
                    val syncedAtSec = Instant.now().epochSecond
                    val firstSync = link.lastSyncedAtSec == null
                    playlistRepository.recordYouTubeMusicRemoteItems(
                        remotePlaylistId = link.remotePlaylistId,
                        tracks = tracks,
                        firstLoad = firstSync,
                        loadedAtSec = syncedAtSec,
                    )
                    if (link.primary == CrossSyncPrimary.LOCAL) {
                        playlistRepository.markYouTubeMusicPlaylistSynced(link.localPlaylistId, syncedAtSec)
                        playlistsSynced++
                        return@onSuccess
                    }
                    val log = playlistRepository.syncLinkedPlaylist(
                        playlistId = link.localPlaylistId,
                        m3uContent = tracks.toM3u(),
                        replaceExisting = true,
                        firstSync = firstSync,
                        syncedAtSec = syncedAtSec,
                    )
                    playlistRepository.markYouTubeMusicPlaylistSynced(link.localPlaylistId, syncedAtSec)
                    playlistsSynced++
                    tracksMatched += log.added.size
                    tracksNotFound += log.notFound.size
                    if (link.missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD) {
                        val missingUrls = log.notFound.mapTo(mutableSetOf()) { it.sourceEntry }
                        downloadsQueued += trackDownloader.enqueue(
                            playlistId = link.localPlaylistId,
                            tracks = tracks.filter { it.sourceUrl in missingUrls },
                        )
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
        )
    }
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
