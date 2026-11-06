package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.internal.pickAnotherCopy
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamLikeDownloadSource
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
internal class CrossSyncTrackDownloaderImpl @Inject constructor(
    private val downloadControllerSlot: Optional<SoulseekDownloadController>,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val libraryRepository: LibraryRepository,
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val metadataRepository: MetadataRepository,
    private val streamingRepository: dagger.Lazy<StreamingRepository>,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : CrossSyncTrackDownloader {

    init {
        appScope.launch { reconcilePendingDownloads() }
    }

    override suspend fun downloadBlockedReason(): String? {
        val settings = settingsRepository.observeSettings().first()
        val downloadController = downloadControllerSlot.getOrNull() ?: return "Downloads aren't part of this version of Inami."
        return when {
            settings.streamLikeDownloadSource == StreamLikeDownloadSource.SOULSEEK ->
                "Sign in to Soulseek to download the missing songs."
                    .takeIf { downloadController.soulseekAccount.first() == null }
            settings.downloadTreeUri.isNullOrBlank() ->
                "Choose a download folder in Settings, Downloads to download the missing songs."
            else -> null
        }
    }

    override suspend fun enqueue(
        playlistId: Long,
        requests: List<CrossSyncDownloadRequest>,
    ): Int {
        val downloadController = downloadControllerSlot.getOrNull() ?: return 0
        val settings = settingsRepository.observeSettings().first()
        val format = settings.defaultDownloadFormat
        // Overlapping syncs of one playlist must not download the same song twice.
        val alreadyDownloading = playlistRepository.observePendingCrossSyncDownloads(playlistId).first()
            .filter { it.state == PendingCrossSyncState.ACTIVE }
            .mapTo(HashSet()) { it.remoteTrack.sourceId }
        val fresh = requests.filterNot { it.track.sourceId in alreadyDownloading }
        fresh.forEach { request ->
            currentCoroutineContext().ensureActive()
            val download = request.replacement ?: request.track
            val downloadId = downloadController.startDownload(
                track = download,
                format = format,
                // Soulseek saves into app storage without a folder; yt-dlp can't, so it only backs Soulseek up then.
                fallbackToYtDlpIfNoMatch = !settings.downloadTreeUri.isNullOrBlank(),
                quiet = true,
            )
            // A started download is always recorded, even when cancelled now, so switching downloads off can find it.
            if (downloadId != null) {
                withContext(NonCancellable) {
                    runCatching {
                        playlistRepository.recordPendingCrossSyncDownload(
                            playlistId = playlistId,
                            request = request,
                            downloadId = downloadId,
                        )
                    }.onFailure {
                        downloadRepository.cancel(downloadId)
                    }.getOrThrow()
                }
            }
            if (downloadId == null) {
                addDownloadedTrackToPlaylist(
                    playlistId = playlistId,
                    track = request.track,
                    downloaded = download,
                    pendingDownloadId = null,
                )
            } else {
                observePendingDownload(
                    PendingPlaylistTrack(
                        playlistId = playlistId,
                        remoteTrack = request.track,
                        downloadId = downloadId,
                        position = request.position,
                        createdAtSec = Instant.now().epochSecond,
                        replacement = request.replacement,
                    ),
                )
            }
        }
        return fresh.size
    }

    override suspend fun retry(pending: PendingPlaylistTrack, retry: CrossSyncRetry): Boolean {
        val replacement = when (retry) {
            CrossSyncRetry.SameCopy -> pending.replacement
            is CrossSyncRetry.AnotherCopy -> {
                val copy = findAnotherCopy(pending) ?: run {
                    playlistRepository.markPendingCrossSyncDownloadTerminal(
                        downloadId = pending.downloadId,
                        state = PendingCrossSyncState.FAILED,
                        errorReason = "No other copy of this song was found.",
                    )
                    return false
                }
                if (retry.keepDetails) {
                    copy.copy(
                        title = pending.remoteTrack.title,
                        artist = pending.remoteTrack.artist ?: copy.artist,
                        album = pending.remoteTrack.album ?: copy.album,
                        thumbnailUrl = pending.remoteTrack.thumbnailUrl ?: copy.thumbnailUrl,
                    )
                } else {
                    copy
                }
            }
        }
        return enqueue(
            playlistId = pending.playlistId,
            requests = listOf(CrossSyncDownloadRequest(pending.remoteTrack, pending.position, replacement)),
        ) == 1
    }

    private suspend fun findAnotherCopy(pending: PendingPlaylistTrack): RemoteTrack? {
        val original = pending.remoteTrack
        val failedIds = setOfNotNull(original.sourceId, pending.replacement?.sourceId)
        val query = listOfNotNull(original.artist?.takeIf(String::isNotBlank), original.title).joinToString(" ")
        val results = streamingRepository.get().search(query, ANOTHER_COPY_SEARCH_LIMIT)
            .first { it !is InamiResult.Loading }
        val candidates = (results as? InamiResult.Success)?.data.orEmpty()
        return pickAnotherCopy(original, candidates, failedIds)
    }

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
                DownloadState.Queued, is DownloadState.Running, DownloadState.Paused -> observePendingDownload(pending)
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
                        downloaded = pending.replacement ?: pending.remoteTrack,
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
            DownloadState.Paused,
            is DownloadState.Running,
            is DownloadState.WaitingForPermission,
            -> Unit
        }
    }

    private suspend fun addDownloadedTrackToPlaylist(
        playlistId: Long,
        track: RemoteTrack,
        downloaded: RemoteTrack,
        pendingDownloadId: String?,
    ): Boolean {
        libraryRepository.rescanAndAwaitSettled()
        // The file carries the downloaded copy's details; the playlist row stays keyed to the original track.
        val m3uContent = singleTrackM3u(downloaded.title, downloaded.artist, downloaded.durationMs, downloaded.sourceUrl)
        val localSongId = playlistRepository.matchLinkedPlaylistEntry(m3uContent)
            .added.singleOrNull()?.matchedSongId ?: return false
        metadataRepository.enrichDownloadedTrack(settingsRepository.observeSettings().first(), localSongId, downloaded)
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

private const val ANOTHER_COPY_SEARCH_LIMIT = 15
