package com.tanos.inami.data.impl

import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ScanSource
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
internal class CrossSyncTrackDownloaderImpl @Inject constructor(
    private val downloadController: SoulseekDownloadController,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val libraryRepository: LibraryRepository,
    private val playlistRepository: PlaylistRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : CrossSyncTrackDownloader {
    override suspend fun enqueue(playlistId: Long, tracks: List<RemoteTrack>): Int {
        val format = settingsRepository.observeSettings().first().defaultDownloadFormat
        tracks.forEach { track ->
            val downloadId = downloadController.startDownload(
                track = track,
                format = format,
                fallbackToYtDlpIfNoMatch = true,
            )
            if (downloadId == null) {
                addDownloadedTrackToPlaylist(playlistId, track)
            } else {
                appScope.launch {
                    val terminal = downloadRepository.observeDownload(downloadId).first { state ->
                        state is DownloadState.Completed || state is DownloadState.Failed ||
                            state is DownloadState.Cancelled
                    }
                    if (terminal is DownloadState.Completed) {
                        addDownloadedTrackToPlaylist(playlistId, track)
                    }
                }
            }
        }
        return tracks.size
    }

    private suspend fun addDownloadedTrackToPlaylist(playlistId: Long, track: RemoteTrack) {
        rescanAndAwaitSettled()
        val importLog = playlistRepository.syncLinkedPlaylist(
            playlistId = playlistId,
            m3uContent = buildString {
                appendLine("#EXTM3U")
                append("#EXTINF:").append(track.durationMs / 1_000L).append(',')
                if (!track.artist.isNullOrBlank()) append(track.artist).append(" - ")
                appendLine(track.title)
                appendLine(track.sourceUrl)
            },
            replaceExisting = false,
            firstSync = false,
            syncedAtSec = Instant.now().epochSecond,
            softDeleteRemovals = false,
        )
        val localSongId = importLog.added.singleOrNull()?.matchedSongId ?: return
        playlistRepository.replaceOnlineTrackWithLocal(
            playlistId = playlistId,
            remoteTrackId = track.sourceId,
            localSongId = localSongId,
        )
    }

    private suspend fun rescanAndAwaitSettled() {
        val states = libraryRepository.observeScanState()
        libraryRepository.rescan(ScanSource.SAF_TREE)
        withTimeoutOrNull(SCAN_SETTLE_TIMEOUT_MS) {
            val started = withTimeoutOrNull(SCAN_START_TIMEOUT_MS) {
                states.first { it is ScanState.Scanning }
            } != null
            if (started) states.first { it is ScanState.Done || it is ScanState.Error }
        }
    }

    private companion object {
        const val SCAN_START_TIMEOUT_MS = 10_000L
        const val SCAN_SETTLE_TIMEOUT_MS = 180_000L
    }
}
