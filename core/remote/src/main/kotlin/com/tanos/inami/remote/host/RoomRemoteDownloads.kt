package com.tanos.inami.remote.host

import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.data.isOnlineMediaUri
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.remote.protocol.RemoteDownloadDto
import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteDownloadStatus

/**
 * The host's own downloads for devices allowed them (G02, FOCUS §50). Only library songs the host keeps as online
 * links can be downloaded, into the host's own download folder; songs already stored on the host are skipped.
 * [start] hands one song to the platform's download pipeline, and [current] lists the pipeline's downloads.
 */
open class RoomRemoteDownloads(
    private val songs: SongDao,
    private val settings: suspend () -> AppSettings,
    private val start: suspend (RemoteTrack, AppSettings) -> Unit,
    private val current: suspend () -> List<HostDownload>,
) : RemoteHostDownloads {
    /** One download as the host's pipeline reports it. */
    data class HostDownload(val id: String, val title: String, val state: DownloadState)

    override suspend fun downloads(): List<RemoteDownloadDto> = current().takeLast(MAX_ITEMS).map { it.toDto() }

    override suspend fun download(songIds: List<String>): RemoteDownloadStartResult {
        val ids = songIds.map(::remoteId).distinct()
        val current = settings()
        if (current.downloadTreeUri.isNullOrBlank()) return RemoteDownloadStartResult(destinationMissing = true)
        val online = songs.getByIds(ids)
            .filter { !it.isDeleted && it.mediaUri.isOnlineMediaUri() }
            .sortedBy { ids.indexOf(it.id) }
        online.forEach { song ->
            start(RemoteTrack(
                sourceId = song.id.toString(),
                sourceUrl = LibraryStreams.parse(song.mediaUri)?.sourceUrl ?: song.mediaUri,
                title = song.title,
                artist = song.artist.takeIf(String::isNotBlank),
                album = song.album.takeIf(String::isNotBlank),
                durationMs = song.durationMs.coerceAtLeast(0),
                thumbnailUrl = song.artworkUri?.takeIf { it.isOnlineMediaUri() },
                backend = StreamSource.YT_DLP,
            ), current)
        }
        return RemoteDownloadStartResult(online.map { it.id.toString() })
    }

    companion object {
        /** The most recent downloads a device is shown. */
        const val MAX_ITEMS = 100

        /** Only the title and progress leave the host: the pipeline's IDs, messages and file locations don't. */
        fun HostDownload.toDto(): RemoteDownloadDto = RemoteDownloadDto(
            id = logicalHash("download", id).take(32),
            title = title.filterNot(Char::isISOControl).trim().take(RemoteDownloadDto.MAX_TITLE),
            status = when (state) {
                DownloadState.Queued -> RemoteDownloadStatus.QUEUED
                is DownloadState.Running -> RemoteDownloadStatus.RUNNING
                is DownloadState.WaitingForPermission -> RemoteDownloadStatus.WAITING
                is DownloadState.Completed -> RemoteDownloadStatus.DONE
                is DownloadState.Failed -> RemoteDownloadStatus.FAILED
                DownloadState.Cancelled -> RemoteDownloadStatus.CANCELLED
                DownloadState.Paused -> RemoteDownloadStatus.WAITING
                else -> RemoteDownloadStatus.UNKNOWN
            },
            progress = (state as? DownloadState.Running)?.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f),
        )
    }
}
