package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Singleton
internal class CrossSyncTrackDownloaderImpl @Inject constructor(
    private val downloadController: SoulseekDownloadController,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val libraryRepository: LibraryRepository,
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val metadataRepository: MetadataRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : CrossSyncTrackDownloader {

    init {
        appScope.launch { reconcilePendingDownloads() }
    }

    override suspend fun enqueue(
        playlistId: Long,
        requests: List<CrossSyncDownloadRequest>,
    ): Int {
        val format = settingsRepository.observeSettings().first().defaultDownloadFormat
        requests.forEach { request ->
            val downloadId = downloadController.startDownload(
                track = request.track,
                format = format,
                fallbackToYtDlpIfNoMatch = true,
            )
            if (downloadId == null) {
                addDownloadedTrackToPlaylist(
                    playlistId = playlistId,
                    track = request.track,
                    pendingDownloadId = null,
                )
            } else {
                runCatching {
                    playlistRepository.recordPendingCrossSyncDownload(
                        playlistId = playlistId,
                        request = request,
                        downloadId = downloadId,
                    )
                }.onFailure {
                    downloadRepository.cancel(downloadId)
                }.getOrThrow()
                observePendingDownload(
                    PendingPlaylistTrack(
                        playlistId = playlistId,
                        remoteTrack = request.track,
                        downloadId = downloadId,
                        position = request.position,
                        createdAtSec = Instant.now().epochSecond,
                    ),
                )
            }
        }
        return requests.size
    }

    override suspend fun retry(pending: PendingPlaylistTrack): Boolean =
        enqueue(
            playlistId = pending.playlistId,
            requests = listOf(
                CrossSyncDownloadRequest(
                    track = pending.remoteTrack,
                    position = pending.position,
                ),
            ),
        ) == 1

    override suspend fun remove(pending: PendingPlaylistTrack) {
        runCatching { downloadRepository.cancel(pending.downloadId) }
        playlistRepository.removePendingCrossSyncDownload(pending.downloadId)
    }

    private suspend fun reconcilePendingDownloads() {
        playlistRepository.reconcilePendingCrossSyncDownloads()
        val records = downloadRepository.observeAllDownloads().first().associateBy { it.id }
        playlistRepository.pendingCrossSyncDownloads().forEach { pending ->
            when (val state = records[pending.downloadId]?.state) {
                null -> playlistRepository.removePendingCrossSyncDownload(pending.downloadId)
                DownloadState.Queued, is DownloadState.Running -> observePendingDownload(pending)
                else -> handleTerminalState(pending, state)
            }
        }
    }

    private fun observePendingDownload(pending: PendingPlaylistTrack) {
        appScope.launch {
            val terminal = downloadRepository.observeDownload(pending.downloadId).first { state ->
                state is DownloadState.Completed ||
                    state is DownloadState.Failed ||
                    state is DownloadState.WaitingForPermission ||
                    state is DownloadState.Cancelled
            }
            handleTerminalState(pending, terminal)
        }
    }

    private suspend fun handleTerminalState(
        pending: PendingPlaylistTrack,
        terminal: DownloadState,
    ) {
        when (terminal) {
            is DownloadState.Completed -> {
                val result = runCatching {
                    addDownloadedTrackToPlaylist(
                        playlistId = pending.playlistId,
                        track = pending.remoteTrack,
                        pendingDownloadId = pending.downloadId,
                    )
                }
                if (result.getOrDefault(false)) return
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                playlistRepository.markPendingCrossSyncDownloadTerminal(
                    downloadId = pending.downloadId,
                    state = PendingCrossSyncState.FAILED,
                    errorReason = error
                        ?.toUserMessage("Downloaded track was not found after library scan")
                        ?: "Downloaded track was not found after library scan",
                )
            }
            is DownloadState.Failed -> playlistRepository.markPendingCrossSyncDownloadTerminal(
                downloadId = pending.downloadId,
                state = PendingCrossSyncState.FAILED,
                errorReason = terminal.reason,
            )
            DownloadState.Cancelled -> playlistRepository.markPendingCrossSyncDownloadTerminal(
                downloadId = pending.downloadId,
                state = PendingCrossSyncState.CANCELLED,
                errorReason = "Download cancelled",
            )
            DownloadState.Queued,
            is DownloadState.Running,
            is DownloadState.WaitingForPermission,
            -> Unit
        }
    }

    private suspend fun addDownloadedTrackToPlaylist(
        playlistId: Long,
        track: RemoteTrack,
        pendingDownloadId: String?,
    ): Boolean {
        libraryRepository.rescanAndAwaitSettled()
        val m3uContent = singleTrackM3u(track.title, track.artist, track.durationMs, track.sourceUrl)
        val localSongId = playlistRepository.matchLinkedPlaylistEntry(m3uContent)
            .added.singleOrNull()?.matchedSongId ?: return false
        metadataRepository.enrichDownloadedTrack(settingsRepository.observeSettings().first(), localSongId, track)
        return if (pendingDownloadId == null) {
            playlistRepository.replaceOnlineTrackWithLocal(
                playlistId = playlistId,
                remoteTrackId = track.sourceId,
                localSongId = localSongId,
            )
        } else {
            playlistRepository.replacePendingCrossSyncDownload(
                playlistId = playlistId,
                remoteTrackId = track.sourceId,
                localSongId = localSongId,
                downloadId = pendingDownloadId,
            )
        }
    }
}
