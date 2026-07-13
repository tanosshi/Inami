package com.tanos.inami.feature.player

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource

internal fun Song.toStreamDownloadRequest(settings: AppSettings): DownloadRequest? {
    if (source != SongSource.STREAM) return null
    val originalSourceUrl = streamSourceUrl?.takeIf { it.isNotBlank() } ?: return null
    val downloadTreeUri = settings.downloadTreeUri?.takeIf { it.isNotBlank() } ?: return null

    return DownloadRequest(
        track = RemoteTrack(
            sourceId = id.toString(),
            sourceUrl = originalSourceUrl,
            title = title,
            artist = artist.takeIf { it.isNotBlank() },
            album = album.takeIf { it.isNotBlank() },
            durationMs = durationMs,
            thumbnailUrl = artworkUri,
            backend = streamSourceBackend ?: StreamSource.YT_DLP,
        ),
        format = settings.defaultDownloadFormat,
        destTreeUri = downloadTreeUri,
        embedThumbnail = true,
    )
}
